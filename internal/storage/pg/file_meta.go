package pg

import (
	"context"
	"database/sql"
	"time"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/clients/sqldb"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage"
	querier "go.zpotify.ru/zpotify/internal/storage/pg/generated"
	"go.zpotify.ru/zpotify/internal/storage/pg/generated/file_meta_q"
)

type FileMetaStorage struct {
	db  sqldb.DB
	q   querier.Querier
	fmq file_meta_q.Querier
}

func NewFileMetaStorage(db sqldb.DB) *FileMetaStorage {
	return &FileMetaStorage{
		db:  db,
		q:   querier.New(db),
		fmq: file_meta_q.New(db),
	}
}

func (s *FileMetaStorage) Add(ctx context.Context, req domain.FileMeta) (int64, error) {
	storageId := req.StorageId
	if storageId == uuid.Nil {
		storageId = domain.LocalStorageUuid
	}

	params := querier.CreateFileParams{
		FilePath:    req.FilePath,
		DurationSec: int64(req.Duration.Seconds()),
		AddedByID:   req.AddedById,
		SizeBytes:   req.SizeBytes,
		Verified:    req.Verified,
		ContentHash: req.ContentHash,
		StorageID:   storageId,
	}

	id, err := s.q.CreateFile(ctx, params)
	if err != nil {
		return 0, wrapPgErr(err)
	}

	return id, nil
}

func (s *FileMetaStorage) Get(ctx context.Context, fileId int64) (file domain.FileMeta, err error) {
	fileDb, err := s.q.GetFileById(ctx, fileId)
	if err != nil {
		return domain.FileMeta{}, wrapPgErr(err)
	}

	return toFileDomain(fileDb), nil
}

func (s *FileMetaStorage) GetBySongId(ctx context.Context, songId int32) (domain.FileMeta, error) {
	fileDb, err := s.q.GetFileBySongId(ctx, int64(songId))
	if err != nil {
		return domain.FileMeta{}, rerrors.Wrap(err)
	}

	return toFileDomain(fileDb), nil
}

func (s *FileMetaStorage) GetByPath(ctx context.Context, path string) (domain.FileMeta, error) {
	fileDb, err := s.q.GetFileByPath(ctx, path)
	if err != nil {
		return domain.FileMeta{}, wrapPgErr(err)
	}

	return toFileDomain(fileDb), nil
}

func (s *FileMetaStorage) List(ctx context.Context, listReq domain.ListFileMeta) ([]domain.FileMeta, error) {
	//TODO
	//builder := sq.Select(`
	//		tg_unique_id,
	//		tg_file_id,
	//		tg_file_path,
	//		added_by_tg_id,
	//		COALESCE(size_bytes, 0)`).
	//	From("files_meta").
	//	Offset(listReq.Offset).
	//	PlaceholderFormat(sq.Dollar)
	//
	//if listReq.Limit != 0 {
	//	builder = builder.Limit(listReq.Limit)
	//}
	//
	//if listReq.NoSizeBytesFilter {
	//	builder = builder.Where(sq.Eq{"size_bytes": nil})
	//}
	//
	//query, args, err := builder.ToSql()
	//if err != nil {
	//	return nil, rerrors.Wrap(err)
	//}
	//
	//rowScanner, err := s.db.QueryContext(ctx, query, args...)
	//if err != nil {
	//	return nil, wrapPgErr(err)
	//}
	//
	//defer rowScanner.Close()
	//
	files := make([]domain.FileMeta, 0, listReq.Limit)
	//
	//for rowScanner.Next() {
	//	file, err := s.scan(rowScanner)
	//	if err != nil {
	//		return nil, wrapPgErr(err)
	//	}
	//
	//	files = append(files, file)
	//}

	return files, nil
}

func (s *FileMetaStorage) Delete(ctx context.Context, fileId int64) error {
	err := s.q.DeleteFileById(ctx, fileId)
	if err != nil {
		return wrapPgErr(err)
	}

	return nil
}

func (s *FileMetaStorage) Update(ctx context.Context, fileId int64, file domain.File) error {
	params := file_meta_q.UpdateFileMetaParams{
		FilePath:    file.FilePath,
		DurationSec: int64(file.Duration.Seconds()),
		SizeBytes:   file.SizeBytes,
		Verified:    file.Verified,
		ContentHash: file.ContentHash,
		ID:          fileId,
	}

	err := s.fmq.UpdateFileMeta(ctx, params)
	if err != nil {
		return wrapPgErr(err)
	}

	return nil
}

func (s *FileMetaStorage) UpdateLocation(ctx context.Context, fileId int64, storageId uuid.UUID, filePath string) error {
	params := file_meta_q.UpdateFileMetaLocationParams{
		ID:        fileId,
		StorageID: storageId,
		FilePath:  filePath,
	}

	err := s.fmq.UpdateFileMetaLocation(ctx, params)
	if err != nil {
		return wrapPgErr(err)
	}

	return nil
}

//func (s *FileMetaStorage) scan(rs scanner) (file domain.FileMeta, err error) {
//	return file, rs.Scan(
//		&file.UniqueFileId,
//		&file.FileId,
//		&file.FilePath,
//		&file.AddedByTgId,
//		&file.SizeBytes,
//	)
//}

func toFileDomain(f querier.FilesMetum) domain.FileMeta {
	return domain.FileMeta{
		Id: f.ID,
		File: domain.File{
			FilePath:    f.FilePath,
			SizeBytes:   f.SizeBytes,
			Duration:    time.Duration(f.DurationSec) * time.Second,
			Verified:    f.Verified,
			ContentHash: f.ContentHash,
		},
		AddedById: f.AddedByID,
		StorageId: f.StorageID,
	}
}

func (s *FileMetaStorage) GetByHash(ctx context.Context, hash string, userId int64) (domain.FileMeta, error) {
	params := querier.GetFileByHashParams{
		ContentHash: hash,
		AddedByID:   userId,
	}

	fileDb, err := s.q.GetFileByHash(ctx, params)
	if err != nil {
		return domain.FileMeta{}, wrapPgErr(err)
	}

	return toFileDomain(fileDb), nil
}

func (s *FileMetaStorage) GetTotalSizeByUser(ctx context.Context, userId int64) (int64, error) {
	total, err := s.q.GetTotalFileSizeByUser(ctx, userId)
	if err != nil {
		return 0, wrapPgErr(err)
	}

	return total, nil
}

func (s *FileMetaStorage) ExistingIds(ctx context.Context, ids []int64) (map[int64]bool, error) {
	if len(ids) == 0 {
		return map[int64]bool{}, nil
	}

	existingIds, err := s.q.ListExistingFileIds(ctx, ids)
	if err != nil {
		return nil, wrapPgErr(err)
	}

	existing := make(map[int64]bool, len(existingIds))
	for _, id := range existingIds {
		existing[id] = true
	}

	return existing, nil
}

func (s *FileMetaStorage) WithTx(tx *sql.Tx) storage.FileMetaStorage {
	return &FileMetaStorage{
		db:  &txWrapper{tx},
		q:   querier.New(tx),
		fmq: file_meta_q.New(tx),
	}
}
