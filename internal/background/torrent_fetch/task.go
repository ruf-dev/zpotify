package torrent_fetch

import (
	"context"
	"sync"
	"time"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/prowlarr"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/log"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
	"go.zpotify.ru/zpotify/internal/storage"
)

const defaultPeriod = 3 * time.Second
const defaultMaxAttempts int32 = 5

type Config struct {
	Period         time.Duration
	MaxAttempts    int32
	ProwlarrUrl    string
	ProwlarrApiKey string
}

type Task struct {
	stopFunc func()
	once     sync.Once

	storage     storage.TorrentCacheStorage
	cache       *v1.TorrentCacheService
	prowlarr    *prowlarr.Client
	period      time.Duration
	maxAttempts int32
}

func New(dataStorage storage.Storage, cfg Config) (*Task, error) {
	period := cfg.Period
	if period <= 0 {
		period = defaultPeriod
	}
	maxAttempts := cfg.MaxAttempts
	if maxAttempts <= 0 {
		maxAttempts = defaultMaxAttempts
	}
	var client *prowlarr.Client
	if cfg.ProwlarrUrl != "" {
		newClient, err := prowlarr.New(cfg.ProwlarrUrl, cfg.ProwlarrApiKey)
		if err != nil {
			return nil, rerrors.Wrap(err, "error creating prowlarr client for torrent fetches")
		}
		client = newClient
	}
	task := &Task{
		storage:     dataStorage.TorrentCache(),
		cache:       v1.NewTorrentCacheService(dataStorage.TorrentCache()),
		prowlarr:    client,
		period:      period,
		maxAttempts: maxAttempts,
	}
	return task, nil
}

func (t *Task) Start() {
	if t.prowlarr == nil {
		return
	}
	t.once.Do(func() {
		ctx, cancel := context.WithCancel(context.Background())
		t.stopFunc = cancel
		go t.run(ctx)
	})
}

func (t *Task) Stop() {
	if t.stopFunc != nil {
		t.stopFunc()
	}
}

func (t *Task) run(ctx context.Context) {
	t.process(ctx)
	ticker := time.NewTicker(t.period)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			t.process(ctx)
		}
	}
}

func (t *Task) process(ctx context.Context) {
	for {
		if ctx.Err() != nil {
			return
		}
		job, err := t.storage.ClaimNextFetch(ctx)
		if err != nil {
			log.Error(ctx).Err(err).Msg("failed to claim torrent cache fetch job")
			return
		}
		if !job.Valid {
			return
		}
		t.processJob(ctx, job.V)
	}
}

func (t *Task) processJob(ctx context.Context, job domain.TorrentFetchJob) {
	cached, err := t.cache.Get(ctx, job.TorrentId)
	if err != nil {
		t.failJob(ctx, job, err)
		return
	}
	if cached.HasTorrentFile {
		t.markDone(ctx, job.Id)
		return
	}
	if cached.DownloadUrl == "" {
		t.markDone(ctx, job.Id)
		return
	}
	grab, err := t.prowlarr.Grab(ctx, cached.DownloadUrl)
	if err != nil {
		t.failJob(ctx, job, err)
		return
	}
	if grab.MagnetUri != "" {
		_, err = t.cache.SetMagnet(ctx, cached.Id, grab.MagnetUri)
		if err != nil {
			t.failJob(ctx, job, err)
			return
		}
		t.markDone(ctx, job.Id)
		return
	}
	_, err = t.cache.UpsertFromTorrentBytes(ctx, grab.TorrentBytes, cached)
	if err != nil {
		t.failJob(ctx, job, err)
		return
	}
	t.markDone(ctx, job.Id)
}

func (t *Task) markDone(ctx context.Context, jobId int64) {
	err := t.storage.MarkFetchDone(ctx, jobId)
	if err != nil {
		log.Error(ctx).Err(err).Int64("job_id", jobId).Msg("failed to complete torrent cache fetch job")
	}
}

func (t *Task) failJob(ctx context.Context, job domain.TorrentFetchJob, cause error) {
	err := t.storage.MarkFetchFailed(ctx, job.Id, cause.Error(), t.maxAttempts)
	if err != nil {
		log.Error(ctx).Err(err).Int64("job_id", job.Id).Msg("failed to record torrent cache fetch failure")
		return
	}
	log.Warn(ctx).Err(cause).Int64("job_id", job.Id).Msg("torrent cache fetch failed")
}
