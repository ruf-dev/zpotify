package playback_writer

import (
	"context"
	"errors"
	"sync"
	"time"

	"github.com/rs/zerolog/log"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

const (
	initialRetryDelay    = time.Second
	maxRetryDelay        = 30 * time.Second
	shutdownDrainTimeout = 5 * time.Second
)

type Task struct {
	sink  service.PlaybackEventSink
	queue chan []domain.PlaybackEvent

	cancel     context.CancelFunc
	done       chan struct{}
	drain      chan struct{}
	mu         sync.Mutex
	stopped    bool
	startOnce  sync.Once
	stopOnce   sync.Once
	wg         sync.WaitGroup
	retryDelay time.Duration
}

func New(sink service.PlaybackEventSink, queueSize int) *Task {
	task := &Task{
		sink:       sink,
		queue:      make(chan []domain.PlaybackEvent, queueSize),
		done:       make(chan struct{}),
		drain:      make(chan struct{}),
		retryDelay: initialRetryDelay,
	}
	return task
}

func (t *Task) Start() {
	t.startOnce.Do(func() {
		t.mu.Lock()
		if t.stopped {
			t.mu.Unlock()
			return
		}
		ctx, cancel := context.WithCancel(context.Background())
		t.cancel = cancel
		t.wg.Add(1)
		t.mu.Unlock()
		go t.run(ctx)
	})
}

func (t *Task) Stop() {
	t.stopOnce.Do(func() {
		t.mu.Lock()
		t.stopped = true
		close(t.done)
		close(t.drain)
		t.mu.Unlock()

		finished := make(chan struct{})
		go func() {
			t.wg.Wait()
			close(finished)
		}()

		select {
		case <-finished:
			t.cancelContext()
		case <-time.After(shutdownDrainTimeout):
			t.cancelContext()
			<-finished
		}
	})
}

func (t *Task) cancelContext() {
	t.mu.Lock()
	cancel := t.cancel
	t.mu.Unlock()
	if cancel != nil {
		cancel()
	}
}

func (t *Task) Enqueue(ctx context.Context, events []domain.PlaybackEvent) error {
	if len(events) == 0 {
		return nil
	}

	select {
	case <-t.done:
		return rerrors.Wrap(service.ErrPlaybackQueueFull, "error enqueueing playback events: writer stopped")
	default:
	}

	select {
	case <-ctx.Done():
		return rerrors.Wrap(ctx.Err(), "error enqueueing playback events")
	case <-t.done:
		return rerrors.Wrap(service.ErrPlaybackQueueFull, "error enqueueing playback events: writer stopped")
	case t.queue <- events:
		return nil
	default:
		return rerrors.Wrap(service.ErrPlaybackQueueFull, "error enqueueing playback events")
	}
}

func (t *Task) run(ctx context.Context) {
	defer t.wg.Done()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.drain:
			t.drainRemaining(ctx)
			return
		case events := <-t.queue:
			t.writeWithRetry(ctx, events)
		}
	}
}

func (t *Task) drainRemaining(ctx context.Context) {
	for {
		select {
		case events := <-t.queue:
			t.writeWithRetry(ctx, events)
		default:
			return
		}
	}
}

func (t *Task) writeWithRetry(ctx context.Context, events []domain.PlaybackEvent) {
	delay := t.retryDelay
	for {
		err := t.sink.Write(ctx, events)
		if err == nil {
			return
		}
		if errors.Is(err, service_errors.ErrPlaybackSinkRejected) {
			log.Error().Err(err).Msg("dropping permanently rejected playback events")
			return
		}

		log.Warn().Err(err).Msg("error writing playback events to clickhouse, retrying")
		timer := time.NewTimer(delay)
		select {
		case <-ctx.Done():
			if !timer.Stop() {
				select {
				case <-timer.C:
				default:
				}
			}
			return
		case <-timer.C:
		}

		delay *= 2
		if delay > maxRetryDelay {
			delay = maxRetryDelay
		}
	}
}
