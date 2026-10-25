package pgqueue

import (
	"context"
	"encoding/json"
	"sync"
	"time"

	"github.com/lib/pq"
	"github.com/rs/zerolog/log"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/storage"
	"go.zpotify.ru/zpotify/internal/utils"
)

type HandleFunc[T any] func(ctx context.Context, payload T) error

type Provider[T any] struct {
	stop      func()
	jobs      storage.JobStorage
	queueName string
	handle    HandleFunc[T]
	period    time.Duration
	listener  *pq.Listener
	once      sync.Once
}

func New[T any](
	connStr string,
	jobs storage.JobStorage,
	queueName string,
	handle HandleFunc[T],
	period time.Duration,
) *Provider[T] {
	listener := pq.NewListener(connStr, 10*time.Second, time.Minute, func(_ pq.ListenerEventType, err error) {
		if err != nil {
			log.Error().
				Err(err).
				Str("queue", queueName).
				Msg("pgqueue: listener event")
		}
	})
	return &Provider[T]{
		jobs:      jobs,
		queueName: queueName,
		handle:    handle,
		period:    period,
		listener:  listener,
	}
}

func (p *Provider[T]) Start() {
	ctx, cancel := context.WithCancel(context.Background())
	p.stop = cancel

	go p.once.Do(func() {
		err := p.listener.Listen("pgqueue_" + p.queueName)
		if err != nil {
			log.Error().Ctx(ctx).Err(rerrors.Wrap(err)).Str("queue", p.queueName).Msg("pgqueue: failed to listen")
		}

		p.poll(ctx)

		ticker := time.NewTicker(p.period)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-p.listener.NotificationChannel():
				p.poll(ctx)
			case <-ticker.C:
				p.requeueStalled(ctx)
				p.poll(ctx)
			}
		}
	})
}

func (p *Provider[T]) Stop() {
	if p.stop != nil {
		p.stop()
	}
	utils.CloseWithLog(p.listener, "pgqueue listener")
}

func (p *Provider[T]) requeueStalled(ctx context.Context) {
	err := p.jobs.RequeueStalled(ctx)
	if err != nil {
		log.Error().
			Ctx(ctx).
			Err(rerrors.Wrap(err)).
			Str("queue", p.queueName).
			Msg("pgqueue: requeue stalled failed")
	}
}

func (p *Provider[T]) poll(ctx context.Context) {
	jobs, err := p.jobs.Claim(ctx, p.queueName, 10)
	if err != nil {
		log.Error().Ctx(ctx).
			Err(rerrors.Wrap(err)).
			Str("queue", p.queueName).
			Msg("pgqueue: claim failed")
		return
	}
	for _, job := range jobs {
		p.processJob(ctx, job)
	}
}

func (p *Provider[T]) processJob(ctx context.Context, job storage.Job) {
	var payload T
	err := json.Unmarshal(job.Payload, &payload)
	if err != nil {
		log.Error().
			Ctx(ctx).
			Err(rerrors.Wrap(err)).
			Int64("job_id", job.Id).
			Msg("pgqueue: failed to unmarshal payload")
		failErr := p.jobs.Fail(ctx, job.Id, err.Error(), backoff(job.Attempts))
		if failErr != nil {
			log.Error().
				Ctx(ctx).
				Err(rerrors.Wrap(failErr)).
				Int64("job_id", job.Id).
				Msg("pgqueue: failed to record unmarshal error")
		}
		return
	}

	err = p.handle(ctx, payload)
	if err != nil {
		log.Error().Ctx(ctx).Err(rerrors.Wrap(err)).Int64("job_id", job.Id).Msg("pgqueue: handler error")
		failErr := p.jobs.Fail(ctx, job.Id, err.Error(), backoff(job.Attempts))
		if failErr != nil {
			log.Error().Ctx(ctx).Err(rerrors.Wrap(failErr)).Int64("job_id", job.Id).Msg("pgqueue: failed to record handler error")
		}
		return
	}

	completeErr := p.jobs.Complete(ctx, job.Id)
	if completeErr != nil {
		log.Error().Ctx(ctx).Err(rerrors.Wrap(completeErr)).Int64("job_id", job.Id).Msg("pgqueue: failed to mark job completed")
	}
}

func backoff(attempts int32) int32 {
	v := attempts * attempts * 30
	if v > 3600 {
		return 3600
	}
	return v
}
