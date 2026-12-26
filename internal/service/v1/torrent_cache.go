package v1

import (
	"bytes"
	"context"
	"path/filepath"
	"strings"

	"github.com/anacrolix/torrent/metainfo"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/prowlarr"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage"
)

type TorrentCacheService struct {
	storage storage.TorrentCacheStorage
}

func NewTorrentCacheService(cacheStorage storage.TorrentCacheStorage) *TorrentCacheService {
	service := &TorrentCacheService{storage: cacheStorage}
	return service
}

func (s *TorrentCacheService) UpsertFromRelease(
	ctx context.Context,
	release prowlarr.Release,
	downloadPathAndQuery string,
) (domain.TorrentCache, error) {
	seeders := int64(0)
	if release.Seeders != nil {
		seeders = *release.Seeders
	}
	item := domain.TorrentCache{
		InfoHash:      strings.ToLower(release.InfoHash),
		Name:          release.Title,
		TotalSize:     release.SizeBytes,
		MagnetUri:     release.MagnetUrl,
		SourceIndexer: release.Indexer,
		SourceGuid:    release.Guid,
		DownloadUrl:   downloadPathAndQuery,
		Seeders:       seeders,
		PublishedAt:   release.PublishedAt,
	}
	item.DedupKey = torrentCacheDedupKey(item)
	result, err := s.storage.Upsert(ctx, item)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error upserting torrent cache metadata")
	}
	return result, nil
}

func (s *TorrentCacheService) UpsertFromTorrentBytes(
	ctx context.Context,
	torrentFileBytes []byte,
	source domain.TorrentCache,
) (domain.TorrentCache, error) {
	metaInfo, err := metainfo.Load(bytes.NewReader(torrentFileBytes))
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error loading torrent metadata")
	}
	info, err := metaInfo.UnmarshalInfo()
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error unmarshaling torrent info")
	}
	files, fileKinds := torrentCachedFilesOf(info)
	isPrivate := info.Private != nil && *info.Private
	item := source
	item.InfoHash = strings.ToLower(metaInfo.HashInfoBytes().HexString())
	item.Name = info.BestName()
	item.TotalSize = info.TotalLength()
	item.IsPrivate = isPrivate
	item.Trackers = flattenAnnounceList(metaInfo.UpvertedAnnounceList())
	item.TorrentFile = torrentFileBytes
	item.HasTorrentFile = true
	item.FileKinds = fileKinds
	if item.DedupKey == "" {
		item.DedupKey = torrentCacheDedupKey(item)
	}

	row, err := s.storage.Upsert(ctx, item)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error upserting torrent cache file metadata")
	}
	for index := range files {
		files[index].TorrentId = row.Id
	}
	err = s.storage.ReplaceFiles(ctx, row.Id, files)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error replacing torrent cache files")
	}
	return row, nil
}

func (s *TorrentCacheService) SetMagnet(ctx context.Context, id int64, magnetUri string) (domain.TorrentCache, error) {
	row, err := s.storage.SetMagnet(ctx, id, magnetUri)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error setting torrent cache magnet")
	}
	return row, nil
}

func (s *TorrentCacheService) Get(ctx context.Context, id int64) (domain.TorrentCache, error) {
	row, err := s.storage.Get(ctx, id)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error getting cached torrent")
	}
	return row, nil
}

func (s *TorrentCacheService) Search(ctx context.Context, query string) ([]domain.TorrentCache, error) {
	rows, err := s.storage.Search(ctx, query)
	if err != nil {
		return nil, rerrors.Wrap(err, "error searching cached torrents")
	}
	return rows, nil
}

func (s *TorrentCacheService) EnqueueFetch(ctx context.Context, torrent domain.TorrentCache) (domain.TorrentFetchJob, error) {
	dedupKey := torrent.DedupKey
	if dedupKey == "" {
		dedupKey = torrentCacheDedupKey(torrent)
	}
	job, err := s.storage.EnqueueFetch(ctx, dedupKey, torrent.Id)
	if err != nil {
		return domain.TorrentFetchJob{}, rerrors.Wrap(err, "error enqueueing torrent fetch")
	}
	return job, nil
}

func torrentCacheDedupKey(torrent domain.TorrentCache) string {
	if torrent.InfoHash != "" {
		return "info_hash:" + strings.ToLower(torrent.InfoHash)
	}
	if torrent.SourceIndexer != "" || torrent.SourceGuid != "" {
		return "source:" + torrent.SourceIndexer + ":" + torrent.SourceGuid
	}
	if torrent.DownloadUrl != "" {
		return "url:" + torrent.DownloadUrl
	}
	return "name:" + torrent.Name
}

func torrentCachedFilesOf(info metainfo.Info) ([]domain.TorrentCachedFile, []string) {
	infoFiles := info.UpvertedFiles()
	files := make([]domain.TorrentCachedFile, 0, len(infoFiles))
	kinds := make([]string, 0, len(infoFiles))
	seenKinds := make(map[string]struct{})
	for _, infoFile := range infoFiles {
		path := strings.Join(infoFile.BestPath(), "/")
		extension := strings.TrimPrefix(strings.ToLower(filepath.Ext(path)), ".")
		kind := cacheTorrentFileKindOf(extension)
		file := domain.TorrentCachedFile{Path: path, SizeBytes: infoFile.Length, Kind: kind, Extension: extension}
		files = append(files, file)
		if _, ok := seenKinds[kind]; !ok {
			seenKinds[kind] = struct{}{}
			kinds = append(kinds, kind)
		}
	}
	return files, kinds
}

func cacheTorrentFileKindOf(extension string) string {
	switch extension {
	case "mp3", "flac", "ogg", "m4a", "wav", "aac", "opus", "wma", "aiff":
		return domain.TorrentCachedFileKindAudio
	case "mkv", "mp4", "avi", "mov", "webm":
		return domain.TorrentCachedFileKindVideo
	case "jpg", "jpeg", "png", "webp", "gif", "bmp":
		return domain.TorrentCachedFileKindImage
	case "pdf", "epub", "mobi", "azw3", "djvu":
		return domain.TorrentCachedFileKindBook
	case "iso", "exe", "dmg", "pkg", "app", "apk":
		return domain.TorrentCachedFileKindSoftware
	default:
		return domain.TorrentCachedFileKindOther
	}
}
