package pg

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/sqldb"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage"
	"go.zpotify.ru/zpotify/internal/storage/pg/generated/torrent_cache_q"
)

type TorrentCacheStorage struct {
	db sqldb.DB
	q  torrent_cache_q.Querier
}

func NewTorrentCacheStorage(db sqldb.DB) *TorrentCacheStorage {
	store := &TorrentCacheStorage{db: db, q: torrent_cache_q.New(db)}
	return store
}

func (s *TorrentCacheStorage) WithTx(tx *sql.Tx) storage.TorrentCacheStorage {
	dbWrapper := &txWrapper{tx}
	store := &TorrentCacheStorage{db: dbWrapper, q: torrent_cache_q.New(tx)}
	return store
}

func (s *TorrentCacheStorage) Upsert(ctx context.Context, torrent domain.TorrentCache) (domain.TorrentCache, error) {
	trackers := torrent.Trackers
	if trackers == nil {
		trackers = []string{}
	}
	encodedTrackers, err := json.Marshal(trackers)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err, "error marshaling torrent trackers")
	}
	fileKinds := torrent.FileKinds
	if fileKinds == nil {
		fileKinds = []string{}
	}
	params := torrent_cache_q.UpsertTorrentParams{
		DedupKey:       torrent.DedupKey,
		InfoHash:       sql.NullString{String: torrent.InfoHash, Valid: torrent.InfoHash != ""},
		Name:           torrent.Name,
		TotalSize:      torrent.TotalSize,
		IsPrivate:      torrent.IsPrivate,
		Trackers:       encodedTrackers,
		TorrentFile:    torrent.TorrentFile,
		HasTorrentFile: torrent.HasTorrentFile,
		MagnetUri:      torrent.MagnetUri,
		SourceIndexer:  torrent.SourceIndexer,
		SourceGuid:     torrent.SourceGuid,
		DownloadUrl:    torrent.DownloadUrl,
		Seeders:        torrent.Seeders,
		PublishedAt:    sql.NullTime{Time: torrent.PublishedAt, Valid: !torrent.PublishedAt.IsZero()},
		FileKinds:      fileKinds,
	}
	row, err := s.q.UpsertTorrent(ctx, params)
	if err != nil {
		return domain.TorrentCache{}, wrapPgErr(err)
	}
	result, err := torrentCacheDomain(row)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err)
	}
	return result, nil
}

func (s *TorrentCacheStorage) SetMagnet(
	ctx context.Context,
	id int64,
	magnetUri string,
) (domain.TorrentCache, error) {
	params := torrent_cache_q.SetTorrentMagnetParams{MagnetUri: magnetUri, ID: id}
	row, err := s.q.SetTorrentMagnet(ctx, params)
	if err != nil {
		return domain.TorrentCache{}, wrapPgErr(err)
	}
	result, err := torrentCacheDomain(row)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err)
	}
	return result, nil
}

func (s *TorrentCacheStorage) Get(ctx context.Context, id int64) (domain.TorrentCache, error) {
	row, err := s.q.GetTorrentByID(ctx, id)
	if err != nil {
		return domain.TorrentCache{}, wrapPgErr(err)
	}
	result, err := torrentCacheDomain(row)
	if err != nil {
		return domain.TorrentCache{}, rerrors.Wrap(err)
	}
	return result, nil
}

func (s *TorrentCacheStorage) Search(ctx context.Context, query string) ([]domain.TorrentCache, error) {
	rows, err := s.q.SearchTorrentsByName(ctx, query)
	if err != nil {
		return nil, wrapPgErr(err)
	}
	items := make([]domain.TorrentCache, 0, len(rows))
	for _, row := range rows {
		item, itemErr := torrentCacheDomain(row)
		if itemErr != nil {
			return nil, rerrors.Wrap(itemErr)
		}
		items = append(items, item)
	}
	return items, nil
}

func (s *TorrentCacheStorage) ReplaceFiles(ctx context.Context, torrentId int64, files []domain.TorrentCachedFile) error {
	err := s.q.DeleteTorrentFilesByTorrentID(ctx, torrentId)
	if err != nil {
		return wrapPgErr(err)
	}
	for _, file := range files {
		params := torrent_cache_q.InsertTorrentFileParams{
			TorrentID: torrentId,
			Path:      file.Path,
			SizeBytes: file.SizeBytes,
			Kind:      file.Kind,
			Extension: file.Extension,
		}
		err = s.q.InsertTorrentFile(ctx, params)
		if err != nil {
			return wrapPgErr(err)
		}
	}
	return nil
}

func (s *TorrentCacheStorage) EnqueueFetch(
	ctx context.Context,
	dedupKey string,
	torrentId int64,
) (domain.TorrentFetchJob, error) {
	params := torrent_cache_q.EnqueueTorrentFetchJobParams{DedupKey: dedupKey, TorrentID: torrentId}
	row, err := s.q.EnqueueTorrentFetchJob(ctx, params)
	if err != nil {
		return domain.TorrentFetchJob{}, wrapPgErr(err)
	}
	return torrentFetchJobDomain(row), nil
}

func (s *TorrentCacheStorage) ClaimNextFetch(ctx context.Context) (sql.Null[domain.TorrentFetchJob], error) {
	row, err := s.q.ClaimNextTorrentFetchJob(ctx)
	if errors.Is(err, sql.ErrNoRows) {
		return sql.Null[domain.TorrentFetchJob]{}, nil
	}
	if err != nil {
		return sql.Null[domain.TorrentFetchJob]{}, wrapPgErr(err)
	}
	job := torrentFetchJobDomain(row)
	return sql.Null[domain.TorrentFetchJob]{V: job, Valid: true}, nil
}

func (s *TorrentCacheStorage) MarkFetchDone(ctx context.Context, id int64) error {
	err := s.q.MarkTorrentFetchJobDone(ctx, id)
	if err != nil {
		return wrapPgErr(err)
	}
	return nil
}

func (s *TorrentCacheStorage) MarkFetchFailed(ctx context.Context, id int64, errMsg string, maxAttempts int32) error {
	params := torrent_cache_q.MarkTorrentFetchJobFailedParams{ID: id, Error: errMsg, MaxAttempts: maxAttempts}
	err := s.q.MarkTorrentFetchJobFailed(ctx, params)
	if err != nil {
		return wrapPgErr(err)
	}
	return nil
}

func torrentCacheDomain(row torrent_cache_q.Torrent) (domain.TorrentCache, error) {
	trackers := []string{}
	if len(row.Trackers) != 0 {
		err := json.Unmarshal(row.Trackers, &trackers)
		if err != nil {
			return domain.TorrentCache{}, rerrors.Wrap(err, "error unmarshaling torrent trackers")
		}
	}
	item := domain.TorrentCache{
		Id:             row.ID,
		DedupKey:       row.DedupKey,
		InfoHash:       row.InfoHash.String,
		Name:           row.Name,
		TotalSize:      row.TotalSize,
		IsPrivate:      row.IsPrivate,
		Trackers:       trackers,
		TorrentFile:    row.TorrentFile,
		HasTorrentFile: row.HasTorrentFile,
		MagnetUri:      row.MagnetUri,
		SourceIndexer:  row.SourceIndexer,
		SourceGuid:     row.SourceGuid,
		DownloadUrl:    row.DownloadUrl,
		Seeders:        row.Seeders,
		FileKinds:      row.FileKinds,
		CreatedAt:      row.CreatedAt,
	}
	if row.PublishedAt.Valid {
		item.PublishedAt = row.PublishedAt.Time
	}
	return item, nil
}

func torrentFetchJobDomain(row torrent_cache_q.TorrentFetchJob) domain.TorrentFetchJob {
	return domain.TorrentFetchJob{
		Id:        row.ID,
		DedupKey:  row.DedupKey,
		TorrentId: row.TorrentID,
		Status:    row.Status,
		Attempts:  row.Attempts,
		Error:     row.Error,
		CreatedAt: row.CreatedAt,
		UpdatedAt: row.UpdatedAt,
	}
}
