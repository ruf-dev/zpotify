package v1

import (
	"context"
	"fmt"
	"sync"
	"testing"
	"time"

	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

func playbackTestContext(userId int64) context.Context {
	user := user_context.UserContext{UserId: userId}
	return user_context.WithUserContext(context.Background(), user)
}
func playbackTestReport(streamId, deviceId string, seq uint64) domain.PlaybackReport {
	stream := domain.PlaybackStream{StreamId: streamId, DeviceId: deviceId, ClientType: 1, FileId: 1, IsPlaying: true, ClientSeq: seq}
	return domain.PlaybackReport{Stream: stream}
}
func playbackTestEvent(t *testing.T, events <-chan domain.PlaybackWatchEvent) domain.PlaybackWatchEvent {
	t.Helper()
	select {
	case event := <-events:
		return event
	case <-time.After(2 * time.Second):
		t.Fatal("timed out waiting for event")
		return domain.PlaybackWatchEvent{}
	}
}
func Test_PlaybackStore_Eviction(t *testing.T) {
	store := newPlaybackStreamStore(3, 2)
	keyA := PlaybackStoreKey{UserId: 1, StreamId: "a"}
	keyB := PlaybackStoreKey{UserId: 1, StreamId: "b"}
	keyC := PlaybackStoreKey{UserId: 1, StreamId: "c"}
	stream := domain.PlaybackStream{}
	store.Upsert(keyA, stream)
	store.Upsert(keyB, stream)
	_, ok := store.Get(keyA)
	require.True(t, ok)
	evicted := store.Upsert(keyC, stream)
	expected := []PlaybackStoreKey{keyB}
	require.Equal(t, expected, evicted)
	keyD := PlaybackStoreKey{UserId: 2, StreamId: "d"}
	keyE := PlaybackStoreKey{UserId: 2, StreamId: "e"}
	store.Upsert(keyD, stream)
	evicted = store.Upsert(keyE, stream)
	expected = []PlaybackStoreKey{keyA}
	require.Equal(t, expected, evicted)
}
func Test_PlaybackStore_Concurrent(t *testing.T) {
	store := newPlaybackStreamStore(100, 16)
	var group sync.WaitGroup
	for idx := 0; idx < 10; idx++ {
		group.Add(1)
		go func(userId int64) {
			defer group.Done()
			key := PlaybackStoreKey{UserId: userId, StreamId: "stream"}
			stream := domain.PlaybackStream{}
			for count := 0; count < 100; count++ {
				store.Upsert(key, stream)
				store.Get(key)
				store.List(userId)
			}
		}(int64(idx))
	}
	group.Wait()
}
func Test_PlaybackService_ReportScopeAndCommands(t *testing.T) {
	srv := NewPlaybackSyncService(NewPlaybackStreamStore())
	ctx := playbackTestContext(1)
	other := playbackTestContext(2)
	watchCtx, cancel := context.WithCancel(ctx)
	defer cancel()
	events, err := srv.Watch(watchCtx, "device-a")
	require.NoError(t, err)
	require.True(t, playbackTestEvent(t, events).IsSnapshot)
	report := playbackTestReport("a", "device-a", 1)
	first, accepted, err := srv.Report(ctx, report)
	require.NoError(t, err)
	require.True(t, accepted)
	require.EqualValues(t, 1, first.Revision)
	require.NotNil(t, playbackTestEvent(t, events).Stream)
	report.Stream.PositionMs = 10
	_, accepted, err = srv.Report(ctx, report)
	require.NoError(t, err)
	require.False(t, accepted)
	select {
	case <-events:
		t.Fatal("stale report broadcast")
	case <-time.After(20 * time.Millisecond):
	}
	report.Stream.ClientSeq = 2
	report.Stream.Queue = &domain.PlaybackQueue{Tracks: []domain.PlaybackQueueItem{{FileId: 2}}}
	updated, accepted, err := srv.Report(ctx, report)
	require.NoError(t, err)
	require.True(t, accepted)
	require.EqualValues(t, 2, updated.Revision)
	require.EqualValues(t, 10, playbackTestEvent(t, events).Stream.PositionMs)
	second := playbackTestReport("b", "device-b", 1)
	_, _, err = srv.Report(ctx, second)
	require.NoError(t, err)
	playbackTestEvent(t, events)
	streams, _, err := srv.List(ctx)
	require.NoError(t, err)
	require.Len(t, streams, 2)
	require.True(t, streams[1].IsPlaying)
	require.EqualValues(t, 10, streams[1].PositionMs)
	streams, _, err = srv.List(other)
	require.NoError(t, err)
	require.Empty(t, streams)
	err = srv.CloseStream(other, "a", "device-a")
	require.ErrorIs(t, err, service_errors.ErrPlaybackStreamNotFound)
	err = srv.CloseStream(ctx, "a", "wrong")
	require.ErrorIs(t, err, service_errors.ErrPlaybackDeviceMismatch)
	command := domain.PlaybackCommand{TargetStreamId: "a", Type: 1}
	_, _, err = srv.SendCommand(other, command)
	require.ErrorIs(t, err, service_errors.ErrPlaybackStreamNotFound)
	result, delivered, err := srv.SendCommand(ctx, command)
	require.NoError(t, err)
	require.True(t, delivered)
	require.NotEmpty(t, result.CommandId)
	require.Equal(t, 20*time.Second, result.ExpiresAt.Sub(result.IssuedAt))
	require.Equal(t, result.CommandId, playbackTestEvent(t, events).Command.CommandId)
	command.TargetStreamId = "b"
	_, _, err = srv.SendCommand(ctx, command)
	require.ErrorIs(t, err, service_errors.ErrPlaybackTargetOffline)
	err = srv.CloseStream(ctx, "a", "device-a")
	require.NoError(t, err)
	require.Equal(t, "a", playbackTestEvent(t, events).RemovedStreamId)
}
func Test_PlaybackService_Validation(t *testing.T) {
	srv := NewPlaybackSyncService(NewPlaybackStreamStore())
	ctx := playbackTestContext(1)
	report := playbackTestReport("a", "device", 1)
	_, _, err := srv.Report(ctx, report)
	require.NoError(t, err)
	commands := []domain.PlaybackCommand{{TargetStreamId: "a", Type: 5}, {TargetStreamId: "a", Type: 6}, {TargetStreamId: "a", Type: 6, Queue: &domain.PlaybackQueue{Tracks: make([]domain.PlaybackQueueItem, 501)}}}
	for idx, command := range commands {
		_, _, err = srv.SendCommand(ctx, command)
		if idx == 2 {
			require.ErrorIs(t, err, service_errors.ErrPlaybackQueueTooLarge)
		} else {
			require.ErrorIs(t, err, service_errors.ErrPlaybackInvalid)
		}
	}
}
func Test_PlaybackService_MultipleWatchersAndSlowConsumer(t *testing.T) {
	srv := NewPlaybackSyncService(NewPlaybackStreamStore())
	ctx, cancel := context.WithCancel(playbackTestContext(1))
	defer cancel()
	first, err := srv.Watch(ctx, "device")
	require.NoError(t, err)
	second, err := srv.Watch(ctx, "device")
	require.NoError(t, err)
	other, err := srv.Watch(ctx, "other")
	require.NoError(t, err)
	playbackTestEvent(t, first)
	playbackTestEvent(t, second)
	playbackTestEvent(t, other)
	done := make(chan struct{})
	go func() {
		defer close(done)
		for idx := 1; idx <= 1000; idx++ {
			report := playbackTestReport("a", "device", uint64(idx))
			report.Stream.PositionMs = int64(idx)
			_, _, _ = srv.Report(ctx, report)
		}
	}()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("publisher blocked")
	}
	command := domain.PlaybackCommand{TargetStreamId: "a", Type: 1}
	_, _, err = srv.SendCommand(ctx, command)
	require.NoError(t, err)
	for _, events := range []<-chan domain.PlaybackWatchEvent{first, second} {
		latest := int64(0)
		found := false
		for !found {
			event := playbackTestEvent(t, events)
			if event.Stream != nil {
				latest = event.Stream.PositionMs
			}
			found = event.Command != nil
		}
		require.EqualValues(t, 1000, latest)
	}
	for {
		select {
		case event := <-other:
			require.Nil(t, event.Command)
		default:
			return
		}
	}
}
func Test_PlaybackService_Disabled(t *testing.T) {
	srv := NewDisabledPlaybackSyncService()
	ctx := context.Background()
	enabled, err := srv.GetCapabilities(ctx)
	require.NoError(t, err)
	require.False(t, enabled)
	report := domain.PlaybackReport{}
	_, _, err = srv.Report(ctx, report)
	require.ErrorIs(t, err, service_errors.ErrCrossPlayDisabled)
	_, _, err = srv.List(ctx)
	require.ErrorIs(t, err, service_errors.ErrCrossPlayDisabled)
	_, err = srv.Watch(ctx, "x")
	require.ErrorIs(t, err, service_errors.ErrCrossPlayDisabled)
	command := domain.PlaybackCommand{}
	_, _, err = srv.SendCommand(ctx, command)
	require.ErrorIs(t, err, service_errors.ErrCrossPlayDisabled)
	err = srv.CloseStream(ctx, "x", "y")
	require.ErrorIs(t, err, service_errors.ErrCrossPlayDisabled)
}

func Test_PlaybackService_EvictionBroadcast(t *testing.T) {
	store := newPlaybackStreamStore(10, 1)
	srv := NewPlaybackSyncService(store)
	ctx, cancel := context.WithCancel(playbackTestContext(1))
	defer cancel()
	events, err := srv.Watch(ctx, "device")
	require.NoError(t, err)
	playbackTestEvent(t, events)
	first := playbackTestReport("first", "device", 1)
	_, _, err = srv.Report(ctx, first)
	require.NoError(t, err)
	playbackTestEvent(t, events)
	second := playbackTestReport("second", "device", 1)
	_, _, err = srv.Report(ctx, second)
	require.NoError(t, err)
	removed := playbackTestEvent(t, events)
	upsert := playbackTestEvent(t, events)
	require.Equal(t, "first", removed.RemovedStreamId)
	require.Equal(t, "second", upsert.Stream.StreamId)
	streams, _, err := srv.List(ctx)
	require.NoError(t, err)
	require.Len(t, streams, 1)
	require.Equal(t, "second", streams[0].StreamId)
}

func Test_playbackSubscription_DrainFiltersExpiredCommands(t *testing.T) {
	sub := &playbackSubscription{pending: make(map[string]domain.PlaybackWatchEvent), signal: make(chan struct{}, 1)}
	expired := domain.PlaybackCommand{CommandId: "expired", ExpiresAt: time.Now().Add(-time.Second)}
	live := domain.PlaybackCommand{CommandId: "live", ExpiresAt: time.Now().Add(time.Minute)}
	expiredEvent := domain.PlaybackWatchEvent{Command: &expired}
	liveEvent := domain.PlaybackWatchEvent{Command: &live}
	sub.publish(expiredEvent)
	sub.publish(liveEvent)

	drained := sub.drain()
	require.Len(t, drained, 1)
	require.NotNil(t, drained[0].Command)
	require.Equal(t, "live", drained[0].Command.CommandId)
}

func Test_playbackSubscription_BoundsPendingCommands(t *testing.T) {
	sub := &playbackSubscription{pending: make(map[string]domain.PlaybackWatchEvent), signal: make(chan struct{}, 1)}
	for idx := 0; idx < playbackMaxPendingCmd+10; idx++ {
		cmd := domain.PlaybackCommand{CommandId: fmt.Sprintf("cmd-%d", idx), ExpiresAt: time.Now().Add(time.Minute)}
		cmdEvent := domain.PlaybackWatchEvent{Command: &cmd}
		sub.publish(cmdEvent)
	}

	drained := sub.drain()
	require.Len(t, drained, playbackMaxPendingCmd)
	require.Equal(t, "cmd-10", drained[0].Command.CommandId)
}
