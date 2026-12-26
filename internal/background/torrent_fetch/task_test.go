package torrent_fetch

import (
	"context"
	"database/sql"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/anacrolix/torrent/bencode"
	"github.com/anacrolix/torrent/metainfo"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/clients/prowlarr"
	"go.zpotify.ru/zpotify/internal/domain"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
	"go.zpotify.ru/zpotify/internal/storage"
)

type fetchFakeStore struct {
	mu    sync.Mutex
	rows  map[int64]domain.TorrentCache
	files map[int64][]domain.TorrentCachedFile
	jobs  map[int64]domain.TorrentFetchJob
}

func (f *fetchFakeStore) WithTx(*sql.Tx) storage.TorrentCacheStorage { return f }

func (f *fetchFakeStore) Upsert(_ context.Context, item domain.TorrentCache) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if item.Id == 0 {
		item.Id = 1
	}
	if item.DownloadUrl == "" {
		for _, existing := range f.rows {
			if existing.DedupKey == item.DedupKey {
				item.DownloadUrl = existing.DownloadUrl
			}
		}
	}
	f.rows[item.Id] = item
	return item, nil
}

func (f *fetchFakeStore) SetMagnet(_ context.Context, id int64, magnetUri string) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	row := f.rows[id]
	row.MagnetUri = magnetUri
	f.rows[id] = row
	return row, nil
}

func (f *fetchFakeStore) Get(_ context.Context, id int64) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.rows[id], nil
}

func (f *fetchFakeStore) Search(context.Context, string) ([]domain.TorrentCache, error) {
	return nil, nil
}

func (f *fetchFakeStore) ReplaceFiles(_ context.Context, torrentId int64, files []domain.TorrentCachedFile) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.files[torrentId] = files
	return nil
}

func (f *fetchFakeStore) EnqueueFetch(_ context.Context, dedupKey string, torrentId int64) (domain.TorrentFetchJob, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	for _, job := range f.jobs {
		if job.DedupKey == dedupKey {
			return job, nil
		}
	}
	job := domain.TorrentFetchJob{Id: int64(len(f.jobs) + 1), DedupKey: dedupKey, TorrentId: torrentId, Status: domain.TorrentFetchJobStatusPending}
	f.jobs[job.Id] = job
	return job, nil
}

func (f *fetchFakeStore) ClaimNextFetch(context.Context) (sql.Null[domain.TorrentFetchJob], error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	for id, job := range f.jobs {
		if job.Status == domain.TorrentFetchJobStatusPending {
			job.Status = domain.TorrentFetchJobStatusRunning
			f.jobs[id] = job
			return sql.Null[domain.TorrentFetchJob]{V: job, Valid: true}, nil
		}
	}
	return sql.Null[domain.TorrentFetchJob]{}, nil
}

func (f *fetchFakeStore) MarkFetchDone(_ context.Context, id int64) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	job := f.jobs[id]
	job.Status = domain.TorrentFetchJobStatusDone
	f.jobs[id] = job
	return nil
}

func (f *fetchFakeStore) MarkFetchFailed(_ context.Context, id int64, errMsg string, maxAttempts int32) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	job := f.jobs[id]
	job.Attempts++
	job.Error = errMsg
	job.Status = domain.TorrentFetchJobStatusPending
	if job.Attempts >= maxAttempts {
		job.Status = domain.TorrentFetchJobStatusFailed
	}
	f.jobs[id] = job
	return nil
}

func taskTorrentBytes(t *testing.T) []byte {
	t.Helper()
	info := metainfo.Info{
		PieceLength: 16384,
		Name:        "Cached Album",
		Files:       []metainfo.FileInfo{{Length: 20000, Path: []string{"01.flac"}}},
		Pieces:      make([]byte, 40),
	}
	infoBytes, err := bencode.Marshal(info)
	require.NoError(t, err)
	encoded, err := bencode.Marshal(metainfo.MetaInfo{InfoBytes: infoBytes})
	require.NoError(t, err)
	return encoded
}

func newTestTask(t *testing.T, store storage.TorrentCacheStorage, serverUrl string) *Task {
	t.Helper()
	client, err := prowlarr.New(serverUrl, "test-api-key")
	require.NoError(t, err)
	return &Task{
		storage:     store,
		cache:       v1.NewTorrentCacheService(store),
		prowlarr:    client,
		period:      time.Second,
		maxAttempts: 3,
	}
}

func TestTaskProcessDownloadsOnceAndCachesFiles(t *testing.T) {
	bytes := taskTorrentBytes(t)
	var grabs atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		grabs.Add(1)
		_, _ = w.Write(bytes)
	}))
	defer server.Close()

	store := &fetchFakeStore{rows: map[int64]domain.TorrentCache{}, files: map[int64][]domain.TorrentCachedFile{}, jobs: map[int64]domain.TorrentFetchJob{}}
	task := newTestTask(t, store, server.URL)
	ctx := context.Background()

	seeded, err := task.cache.UpsertFromRelease(ctx, prowlarr.Release{Title: "Cached Album", DownloadUrl: server.URL + "/12/download?link=a"}, "/12/download?link=a")
	require.NoError(t, err)
	jobA, err := task.cache.EnqueueFetch(ctx, seeded)
	require.NoError(t, err)
	jobB, err := task.cache.EnqueueFetch(ctx, seeded)
	require.NoError(t, err)
	require.Equal(t, jobA.Id, jobB.Id)

	task.process(ctx)

	require.EqualValues(t, 1, grabs.Load())
	cached, err := store.Get(ctx, seeded.Id)
	require.NoError(t, err)
	require.True(t, cached.HasTorrentFile)
	require.Equal(t, bytes, cached.TorrentFile)
	require.Len(t, store.files[cached.Id], 1)
	require.Equal(t, domain.TorrentFetchJobStatusDone, store.jobs[jobA.Id].Status)

	task.process(ctx)
	require.EqualValues(t, 1, grabs.Load())
}

func TestTaskProcessStoresMagnetRedirect(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.Redirect(w, r, "magnet:?xt=urn:btih:abcdef1234567890abcdef1234567890abcdef12", http.StatusFound)
	}))
	defer server.Close()

	store := &fetchFakeStore{rows: map[int64]domain.TorrentCache{}, files: map[int64][]domain.TorrentCachedFile{}, jobs: map[int64]domain.TorrentFetchJob{}}
	task := newTestTask(t, store, server.URL)
	ctx := context.Background()
	seeded, err := task.cache.UpsertFromRelease(ctx, prowlarr.Release{Title: "Magnet Album", DownloadUrl: server.URL + "/12/download?link=m"}, "/12/download?link=m")
	require.NoError(t, err)
	_, err = task.cache.EnqueueFetch(ctx, seeded)
	require.NoError(t, err)

	task.process(ctx)

	cached, err := store.Get(ctx, seeded.Id)
	require.NoError(t, err)
	require.True(t, strings.HasPrefix(cached.MagnetUri, "magnet:"))
	require.False(t, cached.HasTorrentFile)
}
