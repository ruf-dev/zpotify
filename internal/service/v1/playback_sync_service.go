package v1

import (
	"context"
	"sort"
	"sync"
	"time"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

const (
	playbackMaxId         = 64
	playbackMaxName       = 100
	playbackMaxContextId  = 128
	playbackMaxQueue      = 500
	playbackOnlineAge     = 60 * time.Second
	playbackCommandTtl    = 20 * time.Second
	playbackHeartbeat     = 20 * time.Second
	playbackMaxPendingCmd = 64
)

type playbackSubscription struct {
	mu       sync.Mutex
	deviceId string
	pending  map[string]domain.PlaybackWatchEvent
	commands []domain.PlaybackCommand
	signal   chan struct{}
	done     <-chan struct{}
	closed   bool
}

func (s *playbackSubscription) publish(event domain.PlaybackWatchEvent) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.closed {
		return
	}
	if event.Command != nil {
		command := *event.Command
		command.Queue = clonePlaybackQueue(command.Queue)
		if command.PositionMs != nil {
			position := *command.PositionMs
			command.PositionMs = &position
		}
		s.commands = append(s.commands, command)
		if len(s.commands) > playbackMaxPendingCmd {
			s.commands = s.commands[len(s.commands)-playbackMaxPendingCmd:]
		}
	} else if event.Stream != nil {
		stream := clonePlaybackStream(*event.Stream)
		event.Stream = &stream
		s.pending[stream.StreamId] = event
	} else {
		s.pending[event.RemovedStreamId] = event
	}
	select {
	case s.signal <- struct{}{}:
	default:
	}
}
func (s *playbackSubscription) drain() []domain.PlaybackWatchEvent {
	s.mu.Lock()
	defer s.mu.Unlock()
	keys := make([]string, 0, len(s.pending))
	for key := range s.pending {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	events := make([]domain.PlaybackWatchEvent, 0, len(keys)+len(s.commands))
	for _, key := range keys {
		events = append(events, s.pending[key])
		delete(s.pending, key)
	}
	now := time.Now()
	for idx := range s.commands {
		command := s.commands[idx]
		if !now.Before(command.ExpiresAt) {
			continue
		}
		event := domain.PlaybackWatchEvent{Command: &command}
		events = append(events, event)
	}
	s.commands = nil
	return events
}

type PlaybackSyncServiceImpl struct {
	mu          sync.Mutex
	store       PlaybackStreamStore
	subscribers map[int64]map[*playbackSubscription]struct{}
}

func NewPlaybackSyncService(store PlaybackStreamStore) *PlaybackSyncServiceImpl {
	return &PlaybackSyncServiceImpl{store: store, subscribers: make(map[int64]map[*playbackSubscription]struct{})}
}
func (s *PlaybackSyncServiceImpl) GetCapabilities(_ context.Context) (bool, error) { return true, nil }
func playbackUser(ctx context.Context) (int64, error) {
	user, ok := user_context.GetUserContext(ctx)
	if !ok {
		return 0, rerrors.Wrap(service_errors.ErrUnauthenticated)
	}
	return user.UserId, nil
}
func playbackQueueValid(queue *domain.PlaybackQueue) error {
	if queue == nil {
		return nil
	}
	if len(queue.Tracks) > playbackMaxQueue {
		return rerrors.Wrap(service_errors.ErrPlaybackQueueTooLarge)
	}
	if len(queue.ContextType) > playbackMaxId || len(queue.ContextId) > playbackMaxContextId || (len(queue.Tracks) > 0 && uint64(queue.CurrentIndex) >= uint64(len(queue.Tracks))) {
		return rerrors.Wrap(service_errors.ErrPlaybackInvalid)
	}
	return nil
}
func playbackOnline(stream domain.PlaybackStream, now time.Time) domain.PlaybackStream {
	stream.IsOnline = now.Sub(stream.UpdatedAt) <= playbackOnlineAge
	return stream
}
func (s *PlaybackSyncServiceImpl) broadcast(userId int64, event domain.PlaybackWatchEvent) {
	for sub := range s.subscribers[userId] {
		sub.publish(event)
	}
}
func (s *PlaybackSyncServiceImpl) list(userId int64, now time.Time) []domain.PlaybackStream {
	streams := s.store.List(userId)
	for idx := range streams {
		streams[idx] = playbackOnline(streams[idx], now)
	}
	sort.Slice(streams, func(left, right int) bool {
		if streams[left].UpdatedAt.Equal(streams[right].UpdatedAt) {
			return streams[left].StreamId < streams[right].StreamId
		}
		return streams[left].UpdatedAt.After(streams[right].UpdatedAt)
	})
	return streams
}
func (s *PlaybackSyncServiceImpl) Report(ctx context.Context, report domain.PlaybackReport) (domain.PlaybackStream, bool, error) {
	userId, err := playbackUser(ctx)
	if err != nil {
		return domain.PlaybackStream{}, false, rerrors.Wrap(err)
	}
	stream := clonePlaybackStream(report.Stream)
	if len(stream.StreamId) == 0 || len(stream.StreamId) > playbackMaxId || len(stream.DeviceId) == 0 || len(stream.DeviceId) > playbackMaxId || len(stream.DeviceName) > playbackMaxName || stream.ClientType < domain.PlaybackClientAndroid || stream.ClientType > domain.PlaybackClientDesktop || stream.FileId <= 0 || stream.PositionMs < 0 || len(report.LastAppliedCommandId) > playbackMaxId {
		return domain.PlaybackStream{}, false, rerrors.Wrap(service_errors.ErrPlaybackInvalid)
	}
	err = playbackQueueValid(stream.Queue)
	if err != nil {
		return domain.PlaybackStream{}, false, rerrors.Wrap(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	key := PlaybackStoreKey{UserId: userId, StreamId: stream.StreamId}
	previous, ok := s.store.Get(key)
	if ok && previous.ClientSeq >= stream.ClientSeq {
		return playbackOnline(previous, time.Now()), false, nil
	}
	stream.Revision = previous.Revision + 1
	stream.UpdatedAt = time.Now()
	stream.IsOnline = true
	evicted := s.store.Upsert(key, stream)
	for _, removed := range evicted {
		event := domain.PlaybackWatchEvent{RemovedStreamId: removed.StreamId}
		s.broadcast(removed.UserId, event)
	}
	event := domain.PlaybackWatchEvent{Stream: &stream}
	s.broadcast(userId, event)
	return stream, true, nil
}
func (s *PlaybackSyncServiceImpl) List(ctx context.Context) ([]domain.PlaybackStream, time.Time, error) {
	userId, err := playbackUser(ctx)
	if err != nil {
		return nil, time.Time{}, rerrors.Wrap(err)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	now := time.Now()
	return s.list(userId, now), now, nil
}
func (s *PlaybackSyncServiceImpl) Watch(ctx context.Context, deviceId string) (<-chan domain.PlaybackWatchEvent, error) {
	userId, err := playbackUser(ctx)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	if len(deviceId) == 0 || len(deviceId) > playbackMaxId {
		return nil, rerrors.Wrap(service_errors.ErrPlaybackInvalid)
	}
	sub := &playbackSubscription{deviceId: deviceId, pending: make(map[string]domain.PlaybackWatchEvent), signal: make(chan struct{}, 1), done: ctx.Done()}
	output := make(chan domain.PlaybackWatchEvent, 64)
	s.mu.Lock()
	if s.subscribers[userId] == nil {
		s.subscribers[userId] = make(map[*playbackSubscription]struct{})
	}
	s.subscribers[userId][sub] = struct{}{}
	now := time.Now()
	snapshot := domain.PlaybackWatchEvent{IsSnapshot: true, Snapshot: s.list(userId, now), ServerTime: now}
	output <- snapshot
	s.mu.Unlock()
	go s.runSubscription(ctx, userId, sub, output)
	return output, nil
}
func (s *PlaybackSyncServiceImpl) runSubscription(ctx context.Context, userId int64, sub *playbackSubscription, output chan domain.PlaybackWatchEvent) {
	ticker := time.NewTicker(playbackHeartbeat)
	defer ticker.Stop()
	defer close(output)
	defer func() {
		s.mu.Lock()
		delete(s.subscribers[userId], sub)
		if len(s.subscribers[userId]) == 0 {
			delete(s.subscribers, userId)
		}
		sub.mu.Lock()
		sub.closed = true
		sub.mu.Unlock()
		s.mu.Unlock()
	}()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			event := domain.PlaybackWatchEvent{Heartbeat: true}
			select {
			case output <- event:
			case <-ctx.Done():
				return
			}
		case <-sub.signal:
			events := sub.drain()
			for _, event := range events {
				if event.Stream != nil {
					stream := playbackOnline(*event.Stream, time.Now())
					event.Stream = &stream
				}
				select {
				case output <- event:
				case <-ctx.Done():
					return
				}
			}
		}
	}
}
func (s *PlaybackSyncServiceImpl) SendCommand(ctx context.Context, command domain.PlaybackCommand) (domain.PlaybackCommand, bool, error) {
	userId, err := playbackUser(ctx)
	if err != nil {
		return domain.PlaybackCommand{}, false, rerrors.Wrap(err)
	}
	if len(command.CommandId) > playbackMaxId || len(command.TargetStreamId) == 0 || len(command.TargetStreamId) > playbackMaxId || command.Type < domain.PlaybackCommandPlay || command.Type > domain.PlaybackCommandPlayQueue || (command.Type == domain.PlaybackCommandSeek && (command.PositionMs == nil || *command.PositionMs < 0)) || (command.Type == domain.PlaybackCommandPlayQueue && command.Queue == nil) {
		return domain.PlaybackCommand{}, false, rerrors.Wrap(service_errors.ErrPlaybackInvalid)
	}
	err = playbackQueueValid(command.Queue)
	if err != nil {
		return domain.PlaybackCommand{}, false, rerrors.Wrap(err)
	}
	command.Queue = clonePlaybackQueue(command.Queue)
	if command.PositionMs != nil {
		position := *command.PositionMs
		command.PositionMs = &position
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	key := PlaybackStoreKey{UserId: userId, StreamId: command.TargetStreamId}
	stream, ok := s.store.Get(key)
	if !ok {
		return domain.PlaybackCommand{}, false, rerrors.Wrap(service_errors.ErrPlaybackStreamNotFound)
	}
	var targets []*playbackSubscription
	for sub := range s.subscribers[userId] {
		if sub.deviceId == stream.DeviceId {
			select {
			case <-sub.done:
			default:
				targets = append(targets, sub)
			}
		}
	}
	if len(targets) == 0 {
		return domain.PlaybackCommand{}, false, rerrors.Wrap(service_errors.ErrPlaybackTargetOffline)
	}
	if command.CommandId == "" {
		command.CommandId = uuid.NewString()
	}
	command.TargetDeviceId = stream.DeviceId
	command.IssuedAt = time.Now()
	command.ExpiresAt = command.IssuedAt.Add(playbackCommandTtl)
	event := domain.PlaybackWatchEvent{Command: &command}
	for _, sub := range targets {
		sub.publish(event)
	}
	return command, true, nil
}
func (s *PlaybackSyncServiceImpl) CloseStream(ctx context.Context, streamId, deviceId string) error {
	userId, err := playbackUser(ctx)
	if err != nil {
		return rerrors.Wrap(err)
	}
	if len(streamId) == 0 || len(streamId) > playbackMaxId || len(deviceId) == 0 || len(deviceId) > playbackMaxId {
		return rerrors.Wrap(service_errors.ErrPlaybackInvalid)
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	key := PlaybackStoreKey{UserId: userId, StreamId: streamId}
	stream, ok := s.store.Get(key)
	if !ok {
		return rerrors.Wrap(service_errors.ErrPlaybackStreamNotFound)
	}
	if stream.DeviceId != deviceId {
		return rerrors.Wrap(service_errors.ErrPlaybackDeviceMismatch)
	}
	s.store.Delete(key)
	event := domain.PlaybackWatchEvent{RemovedStreamId: streamId}
	s.broadcast(userId, event)
	return nil
}

type DisabledPlaybackSyncServiceImpl struct{}

func NewDisabledPlaybackSyncService() *DisabledPlaybackSyncServiceImpl {
	return &DisabledPlaybackSyncServiceImpl{}
}
func (s *DisabledPlaybackSyncServiceImpl) GetCapabilities(_ context.Context) (bool, error) {
	return false, nil
}
func (s *DisabledPlaybackSyncServiceImpl) Report(_ context.Context, _ domain.PlaybackReport) (domain.PlaybackStream, bool, error) {
	return domain.PlaybackStream{}, false, rerrors.Wrap(service_errors.ErrCrossPlayDisabled)
}
func (s *DisabledPlaybackSyncServiceImpl) List(_ context.Context) ([]domain.PlaybackStream, time.Time, error) {
	return nil, time.Time{}, rerrors.Wrap(service_errors.ErrCrossPlayDisabled)
}
func (s *DisabledPlaybackSyncServiceImpl) Watch(_ context.Context, _ string) (<-chan domain.PlaybackWatchEvent, error) {
	return nil, rerrors.Wrap(service_errors.ErrCrossPlayDisabled)
}
func (s *DisabledPlaybackSyncServiceImpl) SendCommand(_ context.Context, _ domain.PlaybackCommand) (domain.PlaybackCommand, bool, error) {
	return domain.PlaybackCommand{}, false, rerrors.Wrap(service_errors.ErrCrossPlayDisabled)
}
func (s *DisabledPlaybackSyncServiceImpl) CloseStream(_ context.Context, _, _ string) error {
	return rerrors.Wrap(service_errors.ErrCrossPlayDisabled)
}
