package playback_writer

import (
	"context"
	"sync"
	"testing"
	"time"

	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

var errTestSink = rerrors.New("test sink failure")

type fakeSink struct {
	failures  int
	attempts  int
	delivered chan struct{}
	once      sync.Once
}

func (f *fakeSink) Write(_ context.Context, _ []domain.PlaybackEvent) error {
	f.attempts++
	if f.attempts <= f.failures {
		return errTestSink
	}
	f.once.Do(func() { close(f.delivered) })
	return nil
}

func Test_TaskRetriesSinkFailure(t *testing.T) {
	sink := &fakeSink{failures: 2, delivered: make(chan struct{})}
	task := New(sink, 1)
	task.retryDelay = time.Millisecond
	task.Start()
	events := []domain.PlaybackEvent{{EventId: "event"}}
	err := task.Enqueue(context.Background(), events)
	require.NoError(t, err)

	select {
	case <-sink.delivered:
	case <-time.After(time.Second):
		t.Fatal("timed out waiting for playback event delivery")
	}
	task.Stop()
	require.Equal(t, 3, sink.attempts)
}

func Test_TaskRejectsFullQueue(t *testing.T) {
	sink := &fakeSink{delivered: make(chan struct{})}
	task := New(sink, 1)
	events := []domain.PlaybackEvent{{EventId: "event"}}
	err := task.Enqueue(context.Background(), events)
	require.NoError(t, err)
	err = task.Enqueue(context.Background(), events)
	require.ErrorIs(t, err, service.ErrPlaybackQueueFull)
	task.Stop()
}

type recordingSink struct {
	mu       sync.Mutex
	batches  []string
	failIds  map[string]int
	attempts map[string]int
	notify   chan string
}

func (s *recordingSink) Write(_ context.Context, events []domain.PlaybackEvent) error {
	id := events[0].EventId
	s.mu.Lock()
	s.attempts[id]++
	s.batches = append(s.batches, id)
	attempt := s.attempts[id]
	shouldFail := s.failIds[id] != 0 && (s.failIds[id] < 0 || attempt <= s.failIds[id])
	s.mu.Unlock()

	if shouldFail {
		if s.failIds[id] < 0 {
			return rerrors.Wrap(service_errors.ErrPlaybackSinkRejected, "permanent rejection")
		}
		return rerrors.New("transient write failure")
	}
	if s.notify != nil {
		select {
		case s.notify <- id:
		default:
		}
	}
	return nil
}

func Test_TaskDrainsQueueOnGracefulStop(t *testing.T) {
	sink := &recordingSink{attempts: map[string]int{}, failIds: map[string]int{}}
	task := New(sink, 8)

	for _, id := range []string{"a", "b", "c"} {
		events := []domain.PlaybackEvent{{EventId: id}}
		err := task.Enqueue(context.Background(), events)
		require.NoError(t, err)
	}
	task.Start()
	task.Stop()

	sink.mu.Lock()
	require.ElementsMatch(t, []string{"a", "b", "c"}, sink.batches)
	sink.mu.Unlock()
}

func Test_TaskDropsPermanentRejectionAndContinues(t *testing.T) {
	sink := &recordingSink{
		attempts: map[string]int{},
		failIds:  map[string]int{"bad": -1},
		notify:   make(chan string, 4),
	}
	task := New(sink, 8)
	task.Start()
	defer task.Stop()

	err := task.Enqueue(context.Background(), []domain.PlaybackEvent{{EventId: "bad"}})
	require.NoError(t, err)
	err = task.Enqueue(context.Background(), []domain.PlaybackEvent{{EventId: "good"}})
	require.NoError(t, err)

	select {
	case id := <-sink.notify:
		require.Equal(t, "good", id)
	case <-time.After(2 * time.Second):
		t.Fatal("timed out waiting for good batch after permanent failure")
	}
	sink.mu.Lock()
	require.Equal(t, 1, sink.attempts["bad"])
	sink.mu.Unlock()
}

func Test_TaskStopBeforeStartAndEnqueueAfterStop(t *testing.T) {
	sink := &fakeSink{delivered: make(chan struct{})}
	task := New(sink, 1)
	task.Stop()
	task.Start()

	err := task.Enqueue(context.Background(), []domain.PlaybackEvent{{EventId: "late"}})
	require.ErrorIs(t, err, service.ErrPlaybackQueueFull)
	require.Zero(t, sink.attempts)
}
