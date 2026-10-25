package torrent_search_health

import (
	"context"
	"sync"
	"time"

	"go.zpotify.ru/zpotify/internal/log"
)

type HealthChecker interface {
	CheckHealth(ctx context.Context) error
}

const period = time.Minute

type Task struct {
	stopFunc func()

	checker HealthChecker
	once    sync.Once
}

func New(checker HealthChecker) *Task {
	return &Task{
		checker: checker,
	}
}

func (t *Task) Start() {
	ctx, cancel := context.WithCancel(context.Background())
	t.stopFunc = cancel

	go t.once.Do(func() {
		t.run(ctx)
	})
}

func (t *Task) Stop() {
	if t.stopFunc != nil {
		t.stopFunc()
	}
}

func (t *Task) run(ctx context.Context) {
	t.check(ctx)

	ticker := time.NewTicker(period)
	for {
		select {
		case <-ctx.Done():
			ticker.Stop()
			return
		case <-ticker.C:
			t.check(ctx)
		}
	}
}

func (t *Task) check(ctx context.Context) {
	err := t.checker.CheckHealth(ctx)
	if err != nil {
		log.Warn(ctx).Err(err).Msg("torrent search indexer is unreachable")
	}
}
