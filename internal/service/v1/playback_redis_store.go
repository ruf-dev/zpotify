package v1

import (
	"context"
	"encoding/json"
	"errors"
	"sort"
	"strconv"
	"sync"
	"time"

	"github.com/redis/go-redis/v9"
	"github.com/rs/zerolog/log"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/utils"
)

const (
	playbackL2KeyPrefix    = "zpotify:crossplay:l2"
	playbackL2TTL          = 24 * time.Hour
	playbackL2GetTimeout   = 150 * time.Millisecond
	playbackL2ListTimeout  = 200 * time.Millisecond
	playbackL2WriteTimeout = 500 * time.Millisecond
	playbackL2QueueSize    = 1024
	playbackL2MaxAttempts  = 3
	playbackL2WarnEvery    = time.Minute
)

type playbackL2OpKind uint8

const (
	playbackL2OpUpsert playbackL2OpKind = iota + 1
	playbackL2OpDelete
)

type playbackL2Op struct {
	key     PlaybackStoreKey
	kind    playbackL2OpKind
	payload []byte
}

type PlaybackRedisStore struct {
	l1        PlaybackStreamStore
	client    redis.UniversalClient
	ops       chan playbackL2Op
	cancel    context.CancelFunc
	closeOnce sync.Once
	wg        sync.WaitGroup
}

func NewPlaybackRedisStore(l1 PlaybackStreamStore, client redis.UniversalClient) *PlaybackRedisStore {
	workerCtx, cancel := context.WithCancel(context.Background())
	store := &PlaybackRedisStore{
		l1:     l1,
		client: client,
		ops:    make(chan playbackL2Op, playbackL2QueueSize),
		cancel: cancel,
	}
	store.wg.Add(1)
	go store.run(workerCtx)
	return store
}

func (s *PlaybackRedisStore) Close() error {
	s.closeOnce.Do(func() {
		s.cancel()
		s.wg.Wait()
		utils.CloseWithLog(s.client, "cross-play redis l2")
	})
	return nil
}

func (s *PlaybackRedisStore) Upsert(key PlaybackStoreKey, stream domain.PlaybackStream) []PlaybackStoreKey {
	evicted := s.l1.Upsert(key, stream)
	payload, err := json.Marshal(stream)
	if err != nil {
		log.Warn().Err(err).Msg("error marshaling cross-play stream for redis l2")
		return evicted
	}
	s.enqueue(playbackL2Op{key: key, kind: playbackL2OpUpsert, payload: payload})
	for _, removed := range evicted {
		s.enqueue(playbackL2Op{key: removed, kind: playbackL2OpDelete})
	}
	return evicted
}

func (s *PlaybackRedisStore) Delete(key PlaybackStoreKey) bool {
	removed := s.l1.Delete(key)
	s.enqueue(playbackL2Op{key: key, kind: playbackL2OpDelete})
	return removed
}

func (s *PlaybackRedisStore) Get(key PlaybackStoreKey) (domain.PlaybackStream, bool) {
	stream, ok := s.l1.Get(key)
	if ok {
		return stream, true
	}

	readCtx, cancel := context.WithTimeout(context.Background(), playbackL2GetTimeout)
	defer cancel()
	raw, err := s.client.Get(readCtx, playbackL2StreamKey(key.UserId, key.StreamId)).Bytes()
	if err != nil {
		return domain.PlaybackStream{}, false
	}
	err = json.Unmarshal(raw, &stream)
	if err != nil {
		return domain.PlaybackStream{}, false
	}
	s.l1.Upsert(key, stream)
	return stream, true
}

func (s *PlaybackRedisStore) List(userId int64) []domain.PlaybackStream {
	local := s.l1.List(userId)

	readCtx, cancel := context.WithTimeout(context.Background(), playbackL2ListTimeout)
	defer cancel()
	ids, err := s.client.SMembers(readCtx, playbackL2IndexKey(userId)).Result()
	if err != nil || len(ids) == 0 {
		return local
	}

	keys := make([]string, 0, len(ids))
	for _, streamId := range ids {
		streamKey := playbackL2StreamKey(userId, streamId)
		keys = append(keys, streamKey)
	}
	values, err := s.client.MGet(readCtx, keys...).Result()
	if err != nil {
		return local
	}

	merged := make(map[string]domain.PlaybackStream, len(local)+len(values))
	for _, stream := range local {
		merged[stream.StreamId] = stream
	}
	for idx, value := range values {
		if idx >= len(ids) {
			break
		}
		raw, ok := value.(string)
		if !ok {
			continue
		}
		var remote domain.PlaybackStream
		err = json.Unmarshal([]byte(raw), &remote)
		if err != nil {
			continue
		}
		streamId := ids[idx]
		localStream, exists := merged[streamId]
		if !exists || playbackL2PreferRemote(remote, localStream) {
			merged[streamId] = remote
		}
		if !exists {
			l1Key := PlaybackStoreKey{UserId: userId, StreamId: streamId}
			s.l1.Upsert(l1Key, remote)
		}
	}

	result := make([]domain.PlaybackStream, 0, len(merged))
	for _, stream := range merged {
		result = append(result, stream)
	}
	sort.Slice(result, func(left, right int) bool {
		if result[left].UpdatedAt.Equal(result[right].UpdatedAt) {
			return result[left].StreamId < result[right].StreamId
		}
		return result[left].UpdatedAt.After(result[right].UpdatedAt)
	})
	return result
}

func (s *PlaybackRedisStore) enqueue(op playbackL2Op) {
	select {
	case s.ops <- op:
	default:
	}
}

func (s *PlaybackRedisStore) run(ctx context.Context) {
	defer s.wg.Done()
	degraded := false
	lastWarn := time.Time{}

	for {
		select {
		case <-ctx.Done():
			return
		case op := <-s.ops:
			err := s.applyWithRetry(ctx, op)
			if ctx.Err() != nil {
				return
			}
			if err == nil {
				if degraded {
					log.Info().Msg("cross-play redis l2 recovered")
				}
				degraded = false
				continue
			}
			now := time.Now()
			if !degraded || now.Sub(lastWarn) >= playbackL2WarnEvery {
				log.Warn().Err(err).Msg("cross-play redis l2 write-behind degraded; running on l1")
				lastWarn = now
			}
			degraded = true
		}
	}
}

func (s *PlaybackRedisStore) applyWithRetry(ctx context.Context, op playbackL2Op) error {
	var lastErr error
	delay := 25 * time.Millisecond
	for attempt := 0; attempt < playbackL2MaxAttempts; attempt++ {
		lastErr = s.apply(ctx, op)
		if lastErr == nil {
			return nil
		}
		timer := time.NewTimer(delay)
		select {
		case <-ctx.Done():
			timer.Stop()
			return rerrors.Wrap(ctx.Err(), "cross-play l2 worker stopped")
		case <-timer.C:
		}
		delay *= 2
	}
	return rerrors.Wrap(lastErr, "cross-play l2 operation failed after retries")
}

func (s *PlaybackRedisStore) apply(ctx context.Context, op playbackL2Op) error {
	err := ctx.Err()
	if err != nil {
		return rerrors.Wrap(err, "cross-play l2 context cancelled")
	}
	writeCtx, cancel := context.WithTimeout(ctx, playbackL2WriteTimeout)
	defer cancel()

	streamKey := playbackL2StreamKey(op.key.UserId, op.key.StreamId)
	indexKey := playbackL2IndexKey(op.key.UserId)
	pipe := s.client.Pipeline()

	switch op.kind {
	case playbackL2OpDelete:
		pipe.Del(writeCtx, streamKey)
		pipe.SRem(writeCtx, indexKey, op.key.StreamId)
	case playbackL2OpUpsert:
		if len(op.payload) == 0 {
			return rerrors.Wrap(errPlaybackL2EmptyPayload)
		}
		pipe.Set(writeCtx, streamKey, op.payload, playbackL2TTL)
		pipe.SAdd(writeCtx, indexKey, op.key.StreamId)
		pipe.Expire(writeCtx, indexKey, playbackL2TTL)
	default:
		return rerrors.Wrap(errPlaybackL2UnknownOp)
	}

	_, err = pipe.Exec(writeCtx)
	if err != nil && !errors.Is(err, redis.Nil) {
		return rerrors.Wrap(err, "error executing cross-play l2 pipeline")
	}
	return nil
}

func playbackL2PreferRemote(remote, local domain.PlaybackStream) bool {
	if remote.UpdatedAt.Equal(local.UpdatedAt) {
		return remote.Revision > local.Revision
	}
	return remote.UpdatedAt.After(local.UpdatedAt)
}

func playbackL2StreamKey(userId int64, streamId string) string {
	return playbackL2KeyPrefix + ":stream:" + strconv.FormatInt(userId, 10) + ":" + streamId
}

func playbackL2IndexKey(userId int64) string {
	return playbackL2KeyPrefix + ":idx:" + strconv.FormatInt(userId, 10)
}
