package sessions_gc

import (
	"context"
	"sync"
	"time"

	"github.com/rs/zerolog/log"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/storage"
)

type Task struct {
	stopFunc        func()
	sessionsStorage storage.SessionStorage

	once   sync.Once
	period time.Duration
}

func New(dataStorage storage.Storage) *Task {
	return &Task{
		sessionsStorage: dataStorage.SessionStorage(),
		period:          time.Second * 10,
	}
}

func (t *Task) Start() {
	ctx, cancel := context.WithCancel(context.Background())
	t.stopFunc = cancel

	go t.once.Do(func() {
		err := t.do(ctx)
		if err != nil {
			log.Error().
				Ctx(ctx).
				Err(err).
				Msg("failed to delete expired sessions")
		}

		ticker := time.NewTicker(t.period)
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				err = t.do(ctx)
				if err != nil {
					log.Error().
						Ctx(ctx).
						Err(err).
						Msg("failed to delete expired sessions")
				}
			}
		}
	})
}

func (t *Task) do(ctx context.Context) error {
	err := t.sessionsStorage.DeleteExpired(ctx)
	if err != nil {
		return rerrors.Wrap(err, "error listing expired sessions")
	}

	return nil
}

func (t *Task) Stop() {
	if t.stopFunc != nil {
		t.stopFunc()
	}
}
