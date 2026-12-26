package v1

import (
	"context"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/prowlarr"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/log"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	"go.zpotify.ru/zpotify/internal/storage"
	"go.zpotify.ru/zpotify/internal/user_errors"
)

const torrentSearchRefreshCooldown = 30 * time.Second

type TorrentSearchServiceConfig struct {
	ProwlarrUrl    string
	ProwlarrApiKey string
}

type torrentImporter interface {
	AddTorrentMagnet(ctx context.Context, magnetUri string) (domain.TorrentMagnetAdd, error)
	UploadTorrentFile(ctx context.Context, torrentFileBytes []byte) (domain.TorrentFile, error)
}

type TorrentSearchService struct {
	torrentStorage storage.TorrentDownloadStorage
	cache          *TorrentCacheService
	importer       torrentImporter
	// prowlarr is nil when no Prowlarr url is configured.
	prowlarr    *prowlarr.Client
	isHealthy   atomic.Bool
	inflight    sync.Map
	lastRefresh sync.Map
}

func NewTorrentSearchService(
	dataStorage storage.Storage,
	importer torrentImporter,
	cfg TorrentSearchServiceConfig,
) (*TorrentSearchService, error) {
	s := &TorrentSearchService{
		torrentStorage: dataStorage.TorrentDownloads(),
		cache:          NewTorrentCacheService(dataStorage.TorrentCache()),
		importer:       importer,
	}

	if cfg.ProwlarrUrl == "" {
		return s, nil
	}

	client, err := prowlarr.New(cfg.ProwlarrUrl, cfg.ProwlarrApiKey)
	if err != nil {
		return nil, rerrors.Wrap(err, "error creating prowlarr client")
	}
	s.prowlarr = client

	return s, nil
}

// Status reports the caller's view of torrent search: hidden, configured but unreachable, or usable.
func (s *TorrentSearchService) Status(ctx context.Context) domain.TorrentSearchStatus {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok || !uCtx.Permissions.CanUpload || s.prowlarr == nil {
		return domain.TorrentSearchStatusDisabled
	}

	if !s.isHealthy.Load() {
		return domain.TorrentSearchStatusUnreachable
	}

	return domain.TorrentSearchStatusAvailable
}

// CheckHealth pings Prowlarr and records the result; a no-op when Prowlarr is not configured.
func (s *TorrentSearchService) CheckHealth(ctx context.Context) error {
	if s.prowlarr == nil {
		s.isHealthy.Store(false)
		return nil
	}

	err := s.prowlarr.Ping(ctx)
	s.isHealthy.Store(err == nil)
	if err != nil {
		return rerrors.Wrap(err, "error pinging prowlarr")
	}

	return nil
}

func (s *TorrentSearchService) Search(
	ctx context.Context,
	query string,
) ([]domain.TorrentSearchResult, bool, error) {
	err := authorizeTorrentSearch(ctx)
	if err != nil {
		return nil, false, rerrors.Wrap(err)
	}

	trimmedQuery := strings.TrimSpace(query)
	if trimmedQuery == "" {
		return nil, false, rerrors.Wrap(service_errors.ErrInvalidTorrentSearchQuery)
	}

	refreshing := s.ensureRefreshStarted(context.WithoutCancel(ctx), trimmedQuery)
	cached, err := s.cache.Search(ctx, trimmedQuery)
	if err != nil {
		return nil, false, rerrors.Wrap(err, "error searching torrent cache")
	}
	results, err := s.cachedSearchResults(ctx, cached)
	if err != nil {
		return nil, false, rerrors.Wrap(err)
	}
	return results, refreshing, nil
}

func (s *TorrentSearchService) ensureRefreshStarted(ctx context.Context, query string) bool {
	if s.prowlarr == nil || !s.isHealthy.Load() {
		return false
	}
	if _, loaded := s.inflight.LoadOrStore(query, struct{}{}); loaded {
		return true
	}
	if lastRaw, ok := s.lastRefresh.Load(query); ok {
		lastTime, isTime := lastRaw.(time.Time)
		if isTime && time.Since(lastTime) < torrentSearchRefreshCooldown {
			s.inflight.Delete(query)
			return false
		}
	}
	s.lastRefresh.Store(query, time.Now())
	go s.cacheProwlarrSearch(ctx, query)
	_, active := s.inflight.Load(query)
	return active
}

func (s *TorrentSearchService) AddResult(ctx context.Context, resultId string) (domain.TorrentMagnetAdd, error) {
	err := authorizeTorrentSearch(ctx)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err)
	}

	source, err := parseTorrentSearchResultId(resultId)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err)
	}

	if source.cacheId != 0 {
		added, cacheErr := s.importCached(ctx, source.cacheId)
		if cacheErr != nil {
			return domain.TorrentMagnetAdd{}, rerrors.Wrap(cacheErr, "error importing cached torrent search result")
		}
		return added, nil
	}
	if s.prowlarr == nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(service_errors.ErrTorrentSearchUnavailable)
	}
	added, err := s.importSource(ctx, source)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error importing torrent search result")
	}

	return added, nil
}

func (s *TorrentSearchService) cachedSearchResults(
	ctx context.Context,
	cached []domain.TorrentCache,
) ([]domain.TorrentSearchResult, error) {
	infoHashes := make([]string, 0, len(cached))
	for _, item := range cached {
		if item.InfoHash != "" {
			infoHashes = append(infoHashes, item.InfoHash)
		}
	}
	importedSet, err := s.importedInfoHashes(ctx, infoHashes)
	if err != nil {
		return nil, rerrors.Wrap(err, "error marking cached torrent search results")
	}
	results := make([]domain.TorrentSearchResult, 0, len(cached))
	for _, item := range cached {
		result := domain.TorrentSearchResult{
			Id:                cacheTorrentSearchResultId(item.Id),
			Title:             item.Name,
			SizeBytes:         item.TotalSize,
			Indexer:           item.SourceIndexer,
			PublishedAt:       item.PublishedAt,
			IsAlreadyImported: item.InfoHash != "" && importedSet[strings.ToLower(item.InfoHash)],
		}
		results = append(results, result)
	}
	return results, nil
}

func (s *TorrentSearchService) cacheProwlarrSearch(ctx context.Context, query string) {
	defer s.inflight.Delete(query)
	ctx, cancel := context.WithTimeout(ctx, 60*time.Second)
	defer cancel()

	releases, err := s.prowlarr.Search(ctx, query)
	if err != nil {
		log.Warn(ctx).Err(err).Msg("failed to refresh torrent search cache")
		return
	}
	filtered := s.filterReleases(releases)
	for _, release := range filtered {
		source, parseErr := parseTorrentSearchResultId(release.resultId)
		if parseErr != nil {
			log.Warn(ctx).Err(parseErr).Msg("failed to parse torrent cache source")
			continue
		}
		row, upsertErr := s.cache.UpsertFromRelease(ctx, release.release, source.downloadPathAndQuery)
		if upsertErr != nil {
			log.Warn(ctx).Err(upsertErr).Msg("failed to cache torrent search result")
			continue
		}
		if row.DownloadUrl == "" || row.HasTorrentFile {
			continue
		}
		_, enqueueErr := s.cache.EnqueueFetch(ctx, row)
		if enqueueErr != nil {
			log.Warn(ctx).Err(enqueueErr).Msg("failed to enqueue torrent cache fetch")
		}
	}
}

type searchedRelease struct {
	resultId string
	release  prowlarr.Release
}

func authorizeTorrentSearch(ctx context.Context) error {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	if !uCtx.Permissions.CanUpload {
		return rerrors.Wrap(user_errors.ErrPermissionDenied, "not allowed to upload file")
	}

	return nil
}

func (s *TorrentSearchService) filterReleases(releases []prowlarr.Release) []searchedRelease {
	kept := make([]searchedRelease, 0, len(releases))
	for _, release := range releases {
		if !strings.EqualFold(release.Protocol, "torrent") {
			continue
		}
		if release.Seeders != nil && *release.Seeders == 0 {
			continue
		}

		resultId, ok := torrentSearchResultIdOf(release, s.prowlarr.BaseUrl())
		if !ok {
			continue
		}

		searched := searchedRelease{
			resultId: resultId,
			release:  release,
		}
		kept = append(kept, searched)
	}

	return kept
}

func (s *TorrentSearchService) importedInfoHashes(ctx context.Context, infoHashes []string) (map[string]bool, error) {
	imported, err := s.torrentStorage.ListImportedInfoHashes(ctx, infoHashes)
	if err != nil {
		return nil, rerrors.Wrap(err, "error listing imported info hashes")
	}
	result := make(map[string]bool, len(imported))
	for _, infoHash := range imported {
		result[strings.ToLower(infoHash)] = true
	}
	return result, nil
}

func (s *TorrentSearchService) importSource(
	ctx context.Context,
	source torrentSearchResultSource,
) (domain.TorrentMagnetAdd, error) {
	if source.magnetUri != "" {
		return s.importMagnet(ctx, source.magnetUri)
	}

	grab, err := s.prowlarr.Grab(ctx, source.downloadPathAndQuery)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(service_errors.ErrTorrentSearchIndexerFailed, err.Error())
	}

	if grab.MagnetUri != "" {
		return s.importMagnet(ctx, grab.MagnetUri)
	}

	cacheCtx, cancelCache := context.WithTimeout(context.WithoutCancel(ctx), 15*time.Second)
	defer cancelCache()
	cacheSource := domain.TorrentCache{DownloadUrl: source.downloadPathAndQuery}
	_, cacheErr := s.cache.UpsertFromTorrentBytes(cacheCtx, grab.TorrentBytes, cacheSource)
	if cacheErr != nil {
		log.Warn(ctx).Err(cacheErr).Msg("failed to cache grabbed torrent file")
	}

	file, err := s.importer.UploadTorrentFile(ctx, grab.TorrentBytes)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error uploading torrent file")
	}

	return domain.TorrentMagnetAdd{UploadId: file.Id}, nil
}

func (s *TorrentSearchService) importCached(ctx context.Context, id int64) (domain.TorrentMagnetAdd, error) {
	cached, err := s.cache.Get(ctx, id)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error getting cached torrent")
	}
	if cached.HasTorrentFile {
		return s.importCachedTorrentFile(ctx, cached)
	}
	if cached.MagnetUri != "" {
		return s.importMagnet(ctx, cached.MagnetUri)
	}
	if cached.DownloadUrl == "" && cached.InfoHash != "" {
		return s.importMagnet(ctx, magnetUriOfInfoHash(cached.InfoHash, cached.Name))
	}
	_, err = s.cache.EnqueueFetch(ctx, cached)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error enqueueing cached torrent fetch")
	}
	deadline := time.NewTimer(30 * time.Second)
	defer deadline.Stop()
	ticker := time.NewTicker(200 * time.Millisecond)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return domain.TorrentMagnetAdd{}, rerrors.Wrap(ctx.Err(), "context canceled while waiting for cached torrent")
		case <-deadline.C:
			if cached.MagnetUri != "" {
				return s.importMagnet(ctx, cached.MagnetUri)
			}
			if cached.DownloadUrl != "" && s.prowlarr != nil {
				source := torrentSearchResultSource{downloadPathAndQuery: cached.DownloadUrl}
				return s.importSource(ctx, source)
			}
			if cached.InfoHash != "" {
				magnetUri := magnetUriOfInfoHash(cached.InfoHash, cached.Name)
				return s.importMagnet(ctx, magnetUri)
			}
			return domain.TorrentMagnetAdd{}, rerrors.Wrap(service_errors.ErrTorrentSearchUnavailable)
		case <-ticker.C:
			cached, err = s.cache.Get(ctx, id)
			if err != nil {
				return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error refreshing cached torrent")
			}
			if cached.HasTorrentFile {
				return s.importCachedTorrentFile(ctx, cached)
			}
			if cached.MagnetUri != "" {
				return s.importMagnet(ctx, cached.MagnetUri)
			}
		}
	}
}

func (s *TorrentSearchService) importCachedTorrentFile(
	ctx context.Context,
	cached domain.TorrentCache,
) (domain.TorrentMagnetAdd, error) {
	file, err := s.importer.UploadTorrentFile(ctx, cached.TorrentFile)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error uploading cached torrent file")
	}
	return domain.TorrentMagnetAdd{UploadId: file.Id}, nil
}

func (s *TorrentSearchService) importMagnet(ctx context.Context, magnetUri string) (domain.TorrentMagnetAdd, error) {
	added, err := s.importer.AddTorrentMagnet(ctx, magnetUri)
	if err != nil {
		return domain.TorrentMagnetAdd{}, rerrors.Wrap(err, "error adding torrent magnet")
	}

	return added, nil
}
