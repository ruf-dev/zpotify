package v1

import (
	"context"
	"database/sql"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"sort"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/prowlarr"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage"
)

const cacheTestTorrentProtocol = "torrent"

const (
	testCacheIndexerName = "TestIndexer"
	testCachePublishDate = "2026-01-02T03:04:05Z"
)

var errFakeTorrentCacheNotFound = rerrors.New("fake torrent cache row not found")

type fakeTorrentCacheStorage struct {
	mu        sync.Mutex
	nextId    int64
	nextJobId int64
	rows      map[int64]domain.TorrentCache
	byDedup   map[string]int64
	files     map[int64][]domain.TorrentCachedFile
	jobs      map[string]domain.TorrentFetchJob
}

func newFakeTorrentCacheStorage() *fakeTorrentCacheStorage {
	return &fakeTorrentCacheStorage{
		rows:    make(map[int64]domain.TorrentCache),
		byDedup: make(map[string]int64),
		files:   make(map[int64][]domain.TorrentCachedFile),
		jobs:    make(map[string]domain.TorrentFetchJob),
	}
}

func (f *fakeTorrentCacheStorage) WithTx(*sql.Tx) storage.TorrentCacheStorage {
	return f
}

func (f *fakeTorrentCacheStorage) Upsert(_ context.Context, torrent domain.TorrentCache) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if existingId, ok := f.byDedup[torrent.DedupKey]; ok {
		existing := f.rows[existingId]
		if torrent.InfoHash != "" {
			existing.InfoHash = torrent.InfoHash
		}
		existing.Name = torrent.Name
		if torrent.TotalSize > 0 {
			existing.TotalSize = torrent.TotalSize
		}
		existing.IsPrivate = torrent.IsPrivate
		if len(torrent.Trackers) > 0 {
			existing.Trackers = torrent.Trackers
		}
		if len(torrent.TorrentFile) > 0 {
			existing.TorrentFile = torrent.TorrentFile
		}
		existing.HasTorrentFile = existing.HasTorrentFile || torrent.HasTorrentFile
		if torrent.MagnetUri != "" {
			existing.MagnetUri = torrent.MagnetUri
		}
		if torrent.SourceIndexer != "" {
			existing.SourceIndexer = torrent.SourceIndexer
		}
		if torrent.SourceGuid != "" {
			existing.SourceGuid = torrent.SourceGuid
		}
		if torrent.DownloadUrl != "" {
			existing.DownloadUrl = torrent.DownloadUrl
		}
		if torrent.Seeders != 0 {
			existing.Seeders = torrent.Seeders
		}
		if !torrent.PublishedAt.IsZero() {
			existing.PublishedAt = torrent.PublishedAt
		}
		if len(torrent.FileKinds) > 0 {
			existing.FileKinds = torrent.FileKinds
		}
		f.rows[existingId] = existing
		return existing, nil
	}
	f.nextId++
	torrent.Id = f.nextId
	f.rows[torrent.Id] = torrent
	f.byDedup[torrent.DedupKey] = torrent.Id
	return torrent, nil
}

func (f *fakeTorrentCacheStorage) SetMagnet(_ context.Context, id int64, magnetUri string) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	row, ok := f.rows[id]
	if !ok {
		return domain.TorrentCache{}, rerrors.Wrap(errFakeTorrentCacheNotFound)
	}
	row.MagnetUri = magnetUri
	f.rows[id] = row
	return row, nil
}

func (f *fakeTorrentCacheStorage) Get(_ context.Context, id int64) (domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	row, ok := f.rows[id]
	if !ok {
		return domain.TorrentCache{}, rerrors.Wrap(errFakeTorrentCacheNotFound)
	}
	return row, nil
}

func (f *fakeTorrentCacheStorage) Search(_ context.Context, query string) ([]domain.TorrentCache, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	items := make([]domain.TorrentCache, 0)
	for _, row := range f.rows {
		if strings.Contains(strings.ToLower(row.Name), strings.ToLower(query)) {
			items = append(items, row)
		}
	}
	sort.Slice(items, func(i, j int) bool { return items[i].Id < items[j].Id })
	return items, nil
}

func (f *fakeTorrentCacheStorage) ReplaceFiles(_ context.Context, torrentId int64, files []domain.TorrentCachedFile) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.files[torrentId] = files
	return nil
}

func (f *fakeTorrentCacheStorage) EnqueueFetch(
	_ context.Context,
	dedupKey string,
	torrentId int64,
) (domain.TorrentFetchJob, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if job, ok := f.jobs[dedupKey]; ok {
		if job.Status == domain.TorrentFetchJobStatusFailed {
			job.Status = domain.TorrentFetchJobStatusPending
			job.Attempts = 0
			f.jobs[dedupKey] = job
		}
		return job, nil
	}
	f.nextJobId++
	job := domain.TorrentFetchJob{
		Id:        f.nextJobId,
		DedupKey:  dedupKey,
		TorrentId: torrentId,
		Status:    domain.TorrentFetchJobStatusPending,
	}
	f.jobs[dedupKey] = job
	return job, nil
}

func (f *fakeTorrentCacheStorage) ClaimNextFetch(context.Context) (sql.Null[domain.TorrentFetchJob], error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	var claimed domain.TorrentFetchJob
	found := false
	for _, job := range f.jobs {
		if job.Status == domain.TorrentFetchJobStatusPending && (!found || job.Id < claimed.Id) {
			claimed = job
			found = true
		}
	}
	if !found {
		return sql.Null[domain.TorrentFetchJob]{}, nil
	}
	claimed.Status = domain.TorrentFetchJobStatusRunning
	f.jobs[claimed.DedupKey] = claimed
	return sql.Null[domain.TorrentFetchJob]{V: claimed, Valid: true}, nil
}

func (f *fakeTorrentCacheStorage) MarkFetchDone(_ context.Context, id int64) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	for key, job := range f.jobs {
		if job.Id == id {
			job.Status = domain.TorrentFetchJobStatusDone
			f.jobs[key] = job
		}
	}
	return nil
}

func (f *fakeTorrentCacheStorage) MarkFetchFailed(_ context.Context, id int64, errMsg string, maxAttempts int32) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	for key, job := range f.jobs {
		if job.Id == id {
			job.Attempts++
			job.Error = errMsg
			job.Status = domain.TorrentFetchJobStatusPending
			if job.Attempts >= maxAttempts {
				job.Status = domain.TorrentFetchJobStatusFailed
			}
			f.jobs[key] = job
		}
	}
	return nil
}

func (f *fakeTorrentCacheStorage) jobCount() int {
	f.mu.Lock()
	defer f.mu.Unlock()
	return len(f.jobs)
}

type fakeCacheDownloadsStorage struct {
	storage.TorrentDownloadStorage
}

func (f *fakeCacheDownloadsStorage) ListImportedInfoHashes(
	context.Context,
	[]string,
) ([]string, error) {
	return nil, nil
}

type fakeTorrentImporter struct {
	mu       sync.Mutex
	uploaded [][]byte
	magnets  []string
}

func (f *fakeTorrentImporter) UploadTorrentFile(_ context.Context, bytes []byte) (domain.TorrentFile, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.uploaded = append(f.uploaded, bytes)
	return domain.TorrentFile{Id: "upload-id"}, nil
}

func (f *fakeTorrentImporter) AddTorrentMagnet(_ context.Context, magnetUri string) (domain.TorrentMagnetAdd, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.magnets = append(f.magnets, magnetUri)
	return domain.TorrentMagnetAdd{UploadId: "magnet-upload-id"}, nil
}

func newUnitTorrentSearchService(
	cacheStore *fakeTorrentCacheStorage,
	importer *fakeTorrentImporter,
	prowlarrUrl string,
) *TorrentSearchService {
	svc := &TorrentSearchService{
		torrentStorage: &fakeCacheDownloadsStorage{},
		cache:          NewTorrentCacheService(cacheStore),
		importer:       importer,
	}
	if prowlarrUrl != "" {
		client, err := prowlarr.New(prowlarrUrl, "test-key")
		if err != nil {
			panic(err)
		}
		svc.prowlarr = client
	}
	return svc
}

func contextWithUploadPermission() context.Context {
	return contextWithPermissions(1, domain.UserPermissions{CanUpload: true})
}

func TestTorrentCache_SearchAndAddFromCacheWithoutProwlarr(t *testing.T) {
	cacheStore := newFakeTorrentCacheStorage()
	importer := &fakeTorrentImporter{}
	torrentBytes := newTestTorrentFileBytes(t)
	svc := newUnitTorrentSearchService(cacheStore, importer, "")

	seeded, err := svc.cache.UpsertFromTorrentBytes(context.Background(), torrentBytes, domain.TorrentCache{Name: "seed"})
	require.NoError(t, err)

	results, _, err := svc.Search(contextWithUploadPermission(), "Album")
	require.NoError(t, err)
	require.Len(t, results, 1)
	require.Equal(t, cacheTorrentSearchResultId(seeded.Id), results[0].Id)

	added, err := svc.AddResult(contextWithUploadPermission(), results[0].Id)
	require.NoError(t, err)
	require.Equal(t, "upload-id", added.UploadId)
	require.Len(t, importer.uploaded, 1)
	require.Equal(t, torrentBytes, importer.uploaded[0])
}

func TestTorrentCache_SearchCachesProwlarrResultsAndAddUsesCachedBytes(t *testing.T) {
	cacheStore := newFakeTorrentCacheStorage()
	importer := &fakeTorrentImporter{}
	torrentBytes := newTestTorrentFileBytes(t)
	var searchCalls atomic.Int32
	var grabCalls atomic.Int32

	mux := http.NewServeMux()
	server := httptest.NewServer(mux)
	defer server.Close()
	mux.HandleFunc("/api/v1/search", func(w http.ResponseWriter, _ *http.Request) {
		searchCalls.Add(1)
		wire := []map[string]any{{
			"guid":        "guid-1",
			"title":       "Pink Album",
			"size":        2048,
			"indexer":     testCacheIndexerName,
			"publishDate": testCachePublishDate,
			"protocol":    cacheTestTorrentProtocol,
			"seeders":     5,
			"infoHash":    "ABCDEF1234567890ABCDEF1234567890ABCDEF12",
			"downloadUrl": server.URL + "/12/download?link=abc",
		}}
		_ = json.NewEncoder(w).Encode(wire)
	})
	mux.HandleFunc("/12/download", func(w http.ResponseWriter, _ *http.Request) {
		grabCalls.Add(1)
		_, _ = w.Write(torrentBytes)
	})

	svc := newUnitTorrentSearchService(cacheStore, importer, server.URL)
	svc.isHealthy.Store(true)
	ctx := contextWithUploadPermission()

	first, _, err := svc.Search(ctx, "pink")
	require.NoError(t, err)
	require.Empty(t, first)

	require.Eventually(t, func() bool {
		cached, searchErr := svc.cache.Search(context.Background(), "pink")
		return searchErr == nil && len(cached) == 1 && cacheStore.jobCount() == 1
	}, 5*time.Second, 20*time.Millisecond)

	cachedRows, err := svc.cache.Search(ctx, "pink")
	require.NoError(t, err)
	jobOne, err := svc.cache.EnqueueFetch(ctx, cachedRows[0])
	require.NoError(t, err)
	jobTwo, err := svc.cache.EnqueueFetch(ctx, cachedRows[0])
	require.NoError(t, err)
	require.Equal(t, jobOne.Id, jobTwo.Id)
	require.Equal(t, 1, cacheStore.jobCount())

	second, _, err := svc.Search(ctx, "pink")
	require.NoError(t, err)
	require.Len(t, second, 1)
	require.Equal(t, cacheTorrentSearchResultId(cachedRows[0].Id), second[0].Id)
	waitForTorrentSearchRefresh(t, svc)

	cachedRows[0], err = svc.cache.UpsertFromTorrentBytes(ctx, torrentBytes, cachedRows[0])
	require.NoError(t, err)
	require.True(t, cachedRows[0].HasTorrentFile)
	require.Equal(t, []string{domain.TorrentCachedFileKindAudio}, cachedRows[0].FileKinds)

	added, err := svc.AddResult(ctx, second[0].Id)
	require.NoError(t, err)
	require.Equal(t, "upload-id", added.UploadId)
	require.EqualValues(t, 0, grabCalls.Load(), "adding an already-cached torrent must not grab from indexer")
	require.GreaterOrEqual(t, searchCalls.Load(), int32(1))
}

func TestCacheTorrentFileKindOf(t *testing.T) {
	cases := map[string]string{
		"flac": domain.TorrentCachedFileKindAudio,
		"mp4":  domain.TorrentCachedFileKindVideo,
		"png":  domain.TorrentCachedFileKindImage,
		"epub": domain.TorrentCachedFileKindBook,
		"iso":  domain.TorrentCachedFileKindSoftware,
		"nfo":  domain.TorrentCachedFileKindOther,
	}
	for extension, expected := range cases {
		require.Equal(t, expected, cacheTorrentFileKindOf(extension))
	}
}

func TestTorrentCache_SearchReportsRefreshingUntilBackgroundRefreshFinishes(t *testing.T) {
	cacheStore := newFakeTorrentCacheStorage()
	importer := &fakeTorrentImporter{}
	var searchCalls atomic.Int32
	unblock := make(chan struct{}, 4)

	mux := http.NewServeMux()
	server := httptest.NewServer(mux)
	defer server.Close()
	mux.HandleFunc("/api/v1/search", func(w http.ResponseWriter, _ *http.Request) {
		searchCalls.Add(1)
		<-unblock
		wire := []map[string]any{{
			"guid":        "guid-refresh",
			"title":       "Cold Cache Hit",
			"size":        4096,
			"indexer":     testCacheIndexerName,
			"publishDate": testCachePublishDate,
			"protocol":    cacheTestTorrentProtocol,
			"seeders":     4,
			"infoHash":    "ABCDEF1234567890ABCDEF1234567890ABCDEF99",
		}}
		_ = json.NewEncoder(w).Encode(wire)
	})

	svc := newUnitTorrentSearchService(cacheStore, importer, server.URL)
	svc.isHealthy.Store(true)
	ctx := contextWithUploadPermission()

	cold, refreshing, err := svc.Search(ctx, "cold")
	require.NoError(t, err)
	require.Empty(t, cold)
	require.True(t, refreshing)

	_, refreshingAgain, err := svc.Search(ctx, "cold")
	require.NoError(t, err)
	require.True(t, refreshingAgain)
	require.LessOrEqual(t, searchCalls.Load(), int32(1), "concurrent poll must not start a second Prowlarr search")

	unblock <- struct{}{}
	waitForTorrentSearchRefresh(t, svc)

	settled, stillRefreshing, err := svc.Search(ctx, "cold")
	require.NoError(t, err)
	require.False(t, stillRefreshing)
	require.Len(t, settled, 1)
	require.Equal(t, "Cold Cache Hit", settled[0].Title)

	_, refreshingNext, err := svc.Search(ctx, "cold")
	require.NoError(t, err)
	require.False(t, refreshingNext, "cooldown must not immediately re-trigger a refresh and loop the UI")
	require.EqualValues(t, 1, searchCalls.Load())
}
