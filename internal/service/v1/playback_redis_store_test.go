package v1_test

import (
	"context"
	"fmt"
	"os"
	"strconv"
	"testing"
	"time"

	"github.com/redis/go-redis/v9"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/domain"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
	"go.zpotify.ru/zpotify/internal/utils"
)

func Test_PlaybackRedisStore_DownRedisKeepsL1FastAndIntact(t *testing.T) {
	client := redis.NewClient(&redis.Options{
		Addr:          "127.0.0.1:1",
		MaxRetries:    -1,
		DialerRetries: 1,
		DialTimeout:   50 * time.Millisecond,
		ReadTimeout:   50 * time.Millisecond,
		WriteTimeout:  50 * time.Millisecond,
	})
	l1 := v1.NewPlaybackStreamStore()
	store := v1.NewPlaybackRedisStore(l1, client)
	t.Cleanup(func() {
		require.NoError(t, store.Close())
	})

	now := time.Now().UTC()
	start := time.Now()
	for i := 0; i < 100; i++ {
		stream := newL2TestStream(fmt.Sprintf("stream-%d", i), now.Add(time.Duration(i)*time.Millisecond))
		key := v1.PlaybackStoreKey{UserId: 42, StreamId: stream.StreamId}
		store.Upsert(key, stream)
	}
	avgWrite := time.Since(start) / 100
	require.Less(t, avgWrite, 20*time.Millisecond, "Upsert must not block on down Redis")

	for i := 90; i < 100; i++ {
		streamId := fmt.Sprintf("stream-%d", i)
		key := v1.PlaybackStoreKey{UserId: 42, StreamId: streamId}
		got, ok := store.Get(key)
		require.True(t, ok)
		require.Equal(t, streamId, got.StreamId)
	}

	listStart := time.Now()
	listed := store.List(42)
	require.Less(t, time.Since(listStart), 20*time.Millisecond)
	require.Len(t, listed, 16, "L1 max user entries cap stays enforced")

	missStart := time.Now()
	_, ok := store.Get(v1.PlaybackStoreKey{UserId: 42, StreamId: "absent"})
	require.False(t, ok)
	require.Less(t, time.Since(missStart), 50*time.Millisecond)

	require.True(t, store.Delete(v1.PlaybackStoreKey{UserId: 42, StreamId: "stream-99"}))
	require.False(t, store.Delete(v1.PlaybackStoreKey{UserId: 42, StreamId: "stream-99"}))
}

func Test_PlaybackRedisStore_RealRedisWriteBehindAndRestart(t *testing.T) {
	addr := os.Getenv("ZPOTIFY_TEST_REDIS_ADDR")
	if addr == "" {
		t.Skip("ZPOTIFY_TEST_REDIS_ADDR is not set")
	}

	ctx := context.Background()
	adminClient := newL2TestRedisClient(t, addr)
	t.Cleanup(func() {
		utils.CloseWithLog(adminClient, "test redis admin client")
	})

	userId := time.Now().UnixNano() % 1000000000
	require.Positive(t, userId)
	indexKey := "zpotify:crossplay:l2:idx:" + strconv.FormatInt(userId, 10)
	cleanupKeys := func() {
		ctxDel, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		defer cancel()
		ids, err := adminClient.SMembers(ctxDel, indexKey).Result()
		require.NoError(t, err)
		for _, id := range ids {
			require.NoError(t, adminClient.Del(ctxDel, l2StreamKey(userId, id)).Err())
		}
		require.NoError(t, adminClient.Del(ctxDel, indexKey).Err())
	}
	cleanupKeys()
	t.Cleanup(cleanupKeys)

	now := time.Now().UTC().Truncate(time.Millisecond)
	songId := int64(555)
	streamA := newL2TestStream("aaaaaaaa-1111-1111-1111-111111111111", now.Add(-time.Minute))
	streamA.SongId = &songId
	streamA.ClientSeq = 41
	streamA.Revision = 3

	store1 := newL2StoreWithClient(t, addr, v1.NewPlaybackStreamStore())
	keyA := v1.PlaybackStoreKey{UserId: userId, StreamId: streamA.StreamId}
	store1.Upsert(keyA, streamA)

	require.Eventually(t, func() bool {
		pingCtx, cancel := context.WithTimeout(ctx, time.Second)
		defer cancel()
		val, err := adminClient.Get(pingCtx, l2StreamKey(userId, streamA.StreamId)).Result()
		if err != nil || val == "" {
			return false
		}
		ttl, err := adminClient.TTL(pingCtx, l2StreamKey(userId, streamA.StreamId)).Result()
		return err == nil && ttl > 23*time.Hour && ttl <= 24*time.Hour
	}, 5*time.Second, 50*time.Millisecond, "expected write-behind to persist stream to Redis with 24h TTL")

	require.NoError(t, store1.Close(), "closing first process L2 store")

	// Simulated restart: fresh L1 and fresh L2 over the same Redis instance.
	l1AfterRestart := v1.NewPlaybackStreamStore()
	store2 := newL2StoreWithClient(t, addr, l1AfterRestart)
	defer func() {
		require.NoError(t, store2.Close())
	}()

	got, ok := store2.Get(keyA)
	require.True(t, ok, "Get should read-through from Redis on L1 miss")
	require.Equal(t, streamA.StreamId, got.StreamId)
	require.Equal(t, streamA.ClientSeq, got.ClientSeq)
	require.Equal(t, streamA.Revision, got.Revision)
	require.Equal(t, streamA.PositionMs, got.PositionMs)
	require.True(t, streamA.UpdatedAt.Equal(got.UpdatedAt), "UpdatedAt changed on read-through: %v vs %v", streamA.UpdatedAt, got.UpdatedAt)
	require.NotNil(t, got.SongId)
	require.Equal(t, songId, *got.SongId)
	require.NotNil(t, got.Queue)
	require.Len(t, got.Queue.Tracks, 2)

	_, inL1 := l1AfterRestart.Get(keyA)
	require.True(t, inL1, "read-through should populate L1")

	streamB := newL2TestStream("bbbbbbbb-2222-2222-2222-222222222222", now)
	store1ForB := newL2StoreWithClient(t, addr, v1.NewPlaybackStreamStore())
	store1ForB.Upsert(v1.PlaybackStoreKey{UserId: userId, StreamId: streamB.StreamId}, streamB)
	require.Eventually(t, func() bool {
		pingCtx, cancel := context.WithTimeout(ctx, time.Second)
		defer cancel()
		ok, err := adminClient.SIsMember(pingCtx, indexKey, streamB.StreamId).Result()
		return err == nil && ok
	}, 5*time.Second, 50*time.Millisecond)
	require.NoError(t, store1ForB.Close())

	l1Fresh := v1.NewPlaybackStreamStore()
	store3 := newL2StoreWithClient(t, addr, l1Fresh)
	defer func() {
		require.NoError(t, store3.Close())
	}()
	listed := store3.List(userId)
	require.Len(t, listed, 2, "List should merge L2 index members after restart")
	_, backfilled := l1Fresh.Get(v1.PlaybackStoreKey{UserId: userId, StreamId: streamB.StreamId})
	require.True(t, backfilled, "List should backfill missing L2 streams into L1")

	// Merge preference: newer L2 revision wins over stale L1 entry, older L2 does not clobber newer L1.
	staleInL1 := streamA
	staleInL1.UpdatedAt = now.Add(-2 * time.Hour)
	staleInL1.ClientSeq = 5
	l1Fresh.Upsert(keyA, staleInL1)
	listedAfterMerge := store3.List(userId)
	for _, item := range listedAfterMerge {
		if item.StreamId == streamA.StreamId {
			require.Equal(t, streamA.ClientSeq, item.ClientSeq, "newer L2 entry should win over stale L1 entry")
		}
	}

	// Delete removes from L1 immediately and L2 asynchronously.
	require.True(t, store3.Delete(keyA))
	_, stillInL1 := l1Fresh.Get(keyA)
	require.False(t, stillInL1)
	require.Eventually(t, func() bool {
		delCtx, cancel := context.WithTimeout(ctx, time.Second)
		defer cancel()
		exists, err := adminClient.Exists(delCtx, l2StreamKey(userId, streamA.StreamId)).Result()
		if err != nil || exists != 0 {
			return false
		}
		member, err := adminClient.SIsMember(delCtx, indexKey, streamA.StreamId).Result()
		return err == nil && !member
	}, 5*time.Second, 50*time.Millisecond, "expected Delete to remove stream key and index member from Redis")
}

func l2StreamKey(userId int64, streamId string) string {
	return "zpotify:crossplay:l2:stream:" + strconv.FormatInt(userId, 10) + ":" + streamId
}

func newL2TestRedisClient(t *testing.T, addr string) *redis.Client {
	t.Helper()
	client := redis.NewClient(&redis.Options{Addr: addr, MaxRetries: -1, DialerRetries: 1})
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	require.NoError(t, client.Ping(ctx).Err())
	return client
}

func newL2StoreWithClient(t *testing.T, addr string, l1 v1.PlaybackStreamStore) *v1.PlaybackRedisStore {
	t.Helper()
	client := newL2TestRedisClient(t, addr)
	store := v1.NewPlaybackRedisStore(l1, client)
	return store
}

func newL2TestStream(streamId string, updatedAt time.Time) domain.PlaybackStream {
	songId := int64(77)
	return domain.PlaybackStream{
		StreamId:   streamId,
		DeviceId:   "device-1",
		DeviceName: "Test Device",
		ClientType: domain.PlaybackClientTypeWeb,
		FileId:     123,
		SongId:     &songId,
		PositionMs: 15000,
		IsPlaying:  true,
		Queue: &domain.PlaybackQueue{
			Tracks: []domain.PlaybackQueueItem{
				{FileId: 123, SongId: &songId},
				{FileId: 124},
			},
			CurrentIndex: 0,
			ContextType:  "album",
			ContextId:    "ctx-1",
		},
		Revision:  1,
		UpdatedAt: updatedAt,
		IsOnline:  true,
		ClientSeq: 1,
	}
}
