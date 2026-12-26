package v1

import (
	"bytes"
	"context"
	"errors"
	"os"
	"path"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/anacrolix/torrent"
	"github.com/anacrolix/torrent/metainfo"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/log"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	"go.zpotify.ru/zpotify/internal/storage"
	"go.zpotify.ru/zpotify/internal/user_errors"
	"go.zpotify.ru/zpotify/internal/utils"
)

// TorrentServiceConfig is the runtime configuration TorrentService needs.
type TorrentServiceConfig struct {
	// DownloadDir must match the torrent client's DataDir - it is where
	// completed payloads are read from during import.
	DownloadDir string
	// MaxConcurrentDownloads caps how many torrents one user may have in an
	// active (queued/downloading/importing) state at once.
	MaxConcurrentDownloads int
	// SeedAfterComplete keeps a torrent registered and seeding after its
	// audio files have been imported, instead of dropping it and deleting
	// its scratch directory.
	SeedAfterComplete bool
	// SeedTimeLimitMinutes is reserved for a future seed-time cap. Nothing
	// enforces it yet; it is carried so the config plumbing already exists.
	SeedTimeLimitMinutes int
	// MetadataTimeout is how long a magnet upload waits for its info dict
	// from peers before giving up.
	MetadataTimeout time.Duration
}

// torrentBroadcaster is the pub/sub side WatchJobs subscribes to. Satisfied by
// *torrent_sync.Broadcaster; declared here since this is where it's consumed.
type torrentBroadcaster interface {
	Subscribe(userId int64) chan domain.TorrentDownload
	Unsubscribe(userId int64, ch chan domain.TorrentDownload)
}

// TorrentService drives user-submitted .torrent downloads: it registers them
// with the shared bittorrent client, restricts them to audio files, and - once
// complete - lands those files in the user's own storage through the same
// upload pipeline direct HTTP uploads use.
type TorrentService struct {
	torrentStorage storage.TorrentDownloadStorage
	torrentCache   *TorrentCacheService
	fileMeta       storage.FileMetaStorage
	userStorage    storage.UserStorage

	binaryStorage storage.BinaryFileStorage
	jobs          storage.JobStorage

	torrentClient *torrent.Client

	cfg TorrentServiceConfig

	// broadcaster is set later (after task creation) for pub/sub updates.
	broadcaster torrentBroadcaster

	// pendingUploads caches parsed-but-not-yet-submitted .torrent files
	// between UploadTorrentFile and the caller's later GetTorrentFile /
	// SubmitTorrentFile calls. See torrent_files.go.
	pendingUploadsMu sync.Mutex
	pendingUploads   map[string]pendingTorrentUpload
}

func NewTorrentService(
	dataStorage storage.Storage,
	binaryStorage storage.BinaryFileStorage,
	torrentClient *torrent.Client,
	cfg TorrentServiceConfig,
) *TorrentService {
	return &TorrentService{
		torrentStorage: dataStorage.TorrentDownloads(),
		torrentCache:   NewTorrentCacheService(dataStorage.TorrentCache()),
		fileMeta:       dataStorage.FileMeta(),
		userStorage:    dataStorage.User(),
		binaryStorage:  binaryStorage,
		jobs:           dataStorage.Jobs(),
		torrentClient:  torrentClient,
		cfg:            cfg,
		pendingUploads: make(map[string]pendingTorrentUpload),
	}
}

// SubmitTorrent registers a .torrent file for download on the caller's behalf
// and returns the id of the tracking row. Only the torrent's audio files are
// downloaded; everything else is skipped.
func (s *TorrentService) SubmitTorrent(ctx context.Context, torrentFileBytes []byte, folderName string) (int64, error) {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return 0, rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	if !uCtx.Permissions.CanUpload {
		return 0, rerrors.Wrap(user_errors.ErrPermissionDenied, "not allowed to upload file")
	}

	if s.torrentClient == nil {
		return 0, rerrors.Wrap(service_errors.ErrTorrentClientUnavailable)
	}

	folderRelDir := ""
	if folderName != "" {
		sanitizedFolderName, sanitizeErr := utils.SanitizeFolderName(folderName)
		if sanitizeErr != nil {
			return 0, rerrors.Wrap(sanitizeErr, "error sanitizing folder name")
		}
		folderRelDir = sanitizedFolderName
	}

	metaInfo, err := metainfo.Load(bytes.NewReader(torrentFileBytes))
	if err != nil {
		return 0, rerrors.Wrap(service_errors.ErrInvalidTorrentFile, err.Error())
	}

	// A magnet-style metainfo carries no info dict, so there is no file list
	// to filter and no way to know what would be downloaded. Only complete
	// .torrent files are accepted.
	info, err := metaInfo.UnmarshalInfo()
	if err != nil {
		return 0, rerrors.Wrap(service_errors.ErrInvalidTorrentFile, "torrent has no usable info dict")
	}
	if len(info.Files) == 0 && info.Length == 0 {
		return 0, rerrors.Wrap(service_errors.ErrInvalidTorrentFile, "torrent has no files")
	}

	infoHash := metaInfo.HashInfoBytes().HexString()

	existing, err := s.torrentStorage.GetByUserAndInfoHash(ctx, uCtx.UserId, infoHash)
	if err != nil {
		return 0, rerrors.Wrap(err, "error checking for an existing torrent download")
	}
	if existing.Valid {
		return existing.V.Id, rerrors.Wrap(service_errors.ErrTorrentAlreadyExists)
	}

	err = s.checkSubmitQuota(ctx, uCtx.UserId, uCtx.Permissions.MaxPendingTracks)
	if err != nil {
		return 0, rerrors.Wrap(err)
	}

	tor, err := s.torrentClient.AddTorrent(metaInfo)
	if err != nil {
		return 0, rerrors.Wrap(err, "error registering torrent with client")
	}

	// For a .torrent upload the info dict is already known, so this returns
	// immediately; the wait only matters if the client had to fetch metadata.
	select {
	case <-tor.GotInfo():
	case <-ctx.Done():
		return 0, rerrors.Wrap(ctx.Err(), "context canceled while waiting for torrent info")
	}
	s.cacheTorrentBytes(ctx, torrentFileBytes)

	audioFiles := applyAudioOnlyPriority(tor)
	if len(audioFiles) == 0 {
		s.dropUnusedTorrent(ctx, infoHash)
		return 0, rerrors.Wrap(service_errors.ErrTorrentHasNoAudioFiles)
	}

	jobId, err := s.finalizeTorrentSubmission(ctx, uCtx, tor, folderRelDir, infoHash, audioFiles)
	if err != nil {
		return 0, rerrors.Wrap(err)
	}

	return jobId, nil
}

// finalizeTorrentSubmission runs the tail shared by SubmitTorrent and
// SubmitTorrentFile once the files to download are already selected and
// prioritized on tor: per-file and total size checks against the caller's
// permissions, the tracking row, initial progress, and starting the download.
func (s *TorrentService) finalizeTorrentSubmission(
	ctx context.Context,
	uCtx user_context.UserContext,
	tor *torrent.Torrent,
	folderRelDir string,
	infoHash string,
	selectedFiles []*torrent.File,
) (int64, error) {
	var totalBytes int64
	fileProgress := make([]domain.TorrentFileProgress, 0, len(selectedFiles))
	for _, file := range selectedFiles {
		if file.Length() > uCtx.Permissions.MaxSongSizeBytes {
			s.dropUnusedTorrent(ctx, infoHash)
			return 0, rerrors.Wrap(service_errors.ErrSongSizeLimitExceeded, file.Path())
		}
		totalBytes += file.Length()

		progress := domain.TorrentFileProgress{Path: file.Path(), DownloadedBytes: 0, TotalBytes: file.Length()}
		fileProgress = append(fileProgress, progress)
	}

	if totalBytes > uCtx.Permissions.MaxTotalUploadBytes {
		s.dropUnusedTorrent(ctx, infoHash)
		return 0, rerrors.Wrap(service_errors.ErrTotalUploadSizeLimitExceeded)
	}

	newDownload := domain.TorrentDownload{
		UserId:      uCtx.UserId,
		FolderName:  folderRelDir,
		InfoHash:    infoHash,
		TorrentName: tor.Name(),
		Trackers:    trackersOf(tor),
		IsPrivate:   isPrivateTorrent(tor),
	}

	row, err := s.torrentStorage.Add(ctx, newDownload)
	if err != nil {
		s.dropUnusedTorrent(ctx, infoHash)
		return 0, rerrors.Wrap(err, "error saving torrent download")
	}

	err = s.torrentStorage.UpdateProgress(ctx, row.Id, 0, totalBytes, fileProgress)
	if err != nil {
		return 0, rerrors.Wrap(err, "error setting initial torrent progress")
	}

	err = s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusDownloading)
	if err != nil {
		return 0, rerrors.Wrap(err, "error marking torrent as downloading")
	}

	// The download itself already started: the caller (applyAudioOnlyPriority
	// or applySelectedPriority) set PiecePriorityNormal on exactly the
	// selected files before calling here. Torrent.DownloadAll() must not be
	// called in addition - it raises every piece, including deliberately
	// skipped files, back to Normal, defeating the selection entirely.

	return row.Id, nil
}

// checkSubmitQuota enforces the caller's pending-upload and concurrent-torrent
// allowances before a new torrent is registered.
func (s *TorrentService) checkSubmitQuota(ctx context.Context, userId int64, maxPendingTracks int64) error {
	files, err := s.binaryStorage.ListFiles(ctx, userId)
	if err != nil {
		return rerrors.Wrap(err, "error listing temp files for limit check")
	}
	if int64(len(files)) >= maxPendingTracks {
		return rerrors.Wrap(service_errors.ErrPendingTrackLimitReached)
	}

	if s.cfg.MaxConcurrentDownloads <= 0 {
		return nil
	}

	rows, err := s.torrentStorage.ListByUser(ctx, userId, "")
	if err != nil {
		return rerrors.Wrap(err, "error listing torrent downloads for limit check")
	}

	active := 0
	for _, row := range rows {
		if isActiveTorrentStatus(row.Status) {
			active++
		}
	}

	if active >= s.cfg.MaxConcurrentDownloads {
		return rerrors.Wrap(service_errors.ErrTorrentConcurrencyLimitReached)
	}

	return nil
}

// isActiveTorrentStatus reports whether a row still occupies one of the
// caller's concurrent-download slots.
func isActiveTorrentStatus(status domain.TorrentDownloadStatus) bool {
	for _, activeStatus := range domain.ActiveTorrentDownloadStatuses {
		if status == activeStatus {
			return true
		}
	}

	return false
}

// GetJob returns one of the caller's torrent jobs.
func (s *TorrentService) GetJob(ctx context.Context, jobId int64) (domain.TorrentDownload, error) {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return domain.TorrentDownload{}, rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return domain.TorrentDownload{}, rerrors.Wrap(err, "error getting torrent job")
	}

	row, err = s.markDeletedImportedFiles(ctx, row)
	if err != nil {
		return domain.TorrentDownload{}, rerrors.Wrap(err, "error checking imported files existence")
	}

	return row, nil
}

// GetMagnet builds a magnet link for one of the caller's torrent jobs.
func (s *TorrentService) GetMagnet(ctx context.Context, jobId int64) (string, error) {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return "", rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return "", rerrors.Wrap(err, "error getting torrent job")
	}

	trackers := row.Trackers
	if len(trackers) == 0 && s.torrentClient != nil {
		tor, isFound := s.lookupTorrent(row.InfoHash)
		if isFound {
			trackers = trackersOf(tor)
		}
	}

	magnetUri, err := buildMagnetUri(row.InfoHash, row.TorrentName, trackers)
	if err != nil {
		return "", rerrors.Wrap(err, "error building magnet uri")
	}

	return magnetUri, nil
}

// ListJobs returns the caller's torrent jobs, optionally narrowed to a single
// upload folder.
func (s *TorrentService) ListJobs(ctx context.Context, folderName string) ([]domain.TorrentDownload, error) {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return nil, rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	rows, err := s.torrentStorage.ListByUser(ctx, uCtx.UserId, folderName)
	if err != nil {
		return nil, rerrors.Wrap(err, "error listing torrent jobs")
	}

	for i, row := range rows {
		row, err = s.markDeletedImportedFiles(ctx, row)
		if err != nil {
			return nil, rerrors.Wrap(err, "error checking imported files existence")
		}
		rows[i] = row
	}

	return rows, nil
}

// CancelJob stops one of the caller's torrent jobs and reclaims its scratch
// space.
func (s *TorrentService) CancelJob(ctx context.Context, jobId int64) error {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error getting torrent job")
	}

	err = s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusCanceled)
	if err != nil {
		return rerrors.Wrap(err, "error marking torrent job canceled")
	}

	s.releaseTorrent(ctx, row)

	return nil
}

// PauseJob suspends data download for one of the caller's torrent jobs
// without releasing its scratch space, so it can be resumed later.
func (s *TorrentService) PauseJob(ctx context.Context, jobId int64) error {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error getting torrent job")
	}

	tor, ok := s.lookupTorrent(row.InfoHash)
	if ok {
		tor.DisallowDataDownload()
	}

	err = s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusPaused)
	if err != nil {
		return rerrors.Wrap(err, "error marking torrent job paused")
	}

	return nil
}

// ResumeJob re-enables data download for one of the caller's paused torrent
// jobs.
func (s *TorrentService) ResumeJob(ctx context.Context, jobId int64) error {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error getting torrent job")
	}

	tor, ok := s.lookupTorrent(row.InfoHash)
	if ok {
		tor.AllowDataDownload()
	}

	err = s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusDownloading)
	if err != nil {
		return rerrors.Wrap(err, "error marking torrent job downloading")
	}

	return nil
}

// DeleteJob stops one of the caller's torrent jobs, reclaims its scratch
// space, and permanently removes its tracking row.
func (s *TorrentService) DeleteJob(ctx context.Context, jobId int64) error {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	row, err := s.torrentStorage.Get(ctx, jobId, uCtx.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error getting torrent job")
	}

	s.releaseTorrent(ctx, row)

	err = s.deleteImportedFiles(ctx, row)
	if err != nil {
		return rerrors.Wrap(err, "error deleting torrent's imported files")
	}

	err = s.torrentStorage.Delete(ctx, row.Id, uCtx.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error deleting torrent job")
	}

	return nil
}

// deleteImportedFiles removes the files_meta row and schedules the physical
// file for deletion (via the garbage collector job queue) for every file the
// torrent already imported - so a deleted torrent doesn't leave its imported
// files dangling on disk or invisibly counted against the user's quota.
func (s *TorrentService) deleteImportedFiles(ctx context.Context, row domain.TorrentDownload) error {
	importedFiles := domain.DecodeTorrentImportedFiles(row.ImportedFiles)

	for _, importedFile := range importedFiles {
		if importedFile.Status != domain.TorrentImportedFileStatusOk || importedFile.FileId == 0 {
			continue
		}

		fileMeta, err := s.fileMeta.Get(ctx, importedFile.FileId)
		if err != nil {
			if errors.Is(err, storage.ErrNotFound) {
				continue
			}
			return rerrors.Wrap(err, "error getting imported file meta")
		}

		err = s.fileMeta.Delete(ctx, importedFile.FileId)
		if err != nil {
			return rerrors.Wrap(err, "error deleting imported file meta")
		}

		err = s.jobs.EnqueueGarbageFile(ctx, fileMeta.StorageId, fileMeta.FilePath)
		if err != nil {
			return rerrors.Wrap(err, "error enqueueing imported file for deletion")
		}
	}

	return nil
}

// markDeletedImportedFiles annotates each successfully-imported file with
// whether its files_meta row still exists, so a torrent job whose files
// were later removed from the library independently (e.g. via the file
// library's own delete) shows that on read instead of silently pretending
// they're still there.
func (s *TorrentService) markDeletedImportedFiles(ctx context.Context, row domain.TorrentDownload) (domain.TorrentDownload, error) {
	importedFiles := domain.DecodeTorrentImportedFiles(row.ImportedFiles)

	ids := make([]int64, 0, len(importedFiles))
	for _, importedFile := range importedFiles {
		if importedFile.Status != domain.TorrentImportedFileStatusOk || importedFile.FileId == 0 {
			continue
		}
		ids = append(ids, importedFile.FileId)
	}

	if len(ids) == 0 {
		return row, nil
	}

	existing, err := s.fileMeta.ExistingIds(ctx, ids)
	if err != nil {
		return domain.TorrentDownload{}, rerrors.Wrap(err, "error checking existing file ids")
	}

	for i, importedFile := range importedFiles {
		if importedFile.Status != domain.TorrentImportedFileStatusOk || importedFile.FileId == 0 {
			continue
		}
		importedFiles[i].FileDeleted = !existing[importedFile.FileId]
	}

	encoded, err := domain.EncodeTorrentImportedFiles(importedFiles)
	if err != nil {
		return domain.TorrentDownload{}, rerrors.Wrap(err, "error encoding imported files")
	}

	row.ImportedFiles = encoded

	return row, nil
}

// ImportCompleted runs the import of a finished torrent. It exists purely so
// the torrent_sync background task - which lives in another package - can
// drive the import inline on the tick that observes completion. It is
// deliberately absent from the service.TorrentService facade interface.
func (s *TorrentService) ImportCompleted(ctx context.Context, row domain.TorrentDownload) error {
	err := s.importCompletedTorrent(ctx, row)
	if err != nil {
		return rerrors.Wrap(err)
	}

	return nil
}

// importCompletedTorrent streams every selected file of a completed torrent
// through the shared upload pipeline into the owner's tmp/{userId}/{folder}
// storage, records the per-file outcome, and then either drops the torrent or
// leaves it seeding.
func (s *TorrentService) importCompletedTorrent(ctx context.Context, row domain.TorrentDownload) error {
	if s.torrentClient == nil {
		return rerrors.Wrap(service_errors.ErrTorrentClientUnavailable)
	}

	tor, ok := s.lookupTorrent(row.InfoHash)
	if !ok {
		return rerrors.Wrap(service_errors.ErrTorrentNotRegistered, row.InfoHash)
	}

	permissions, err := s.userStorage.GetPermissions(ctx, row.UserId)
	if err != nil {
		return rerrors.Wrap(err, "error getting permissions of torrent owner")
	}

	pipeline := uploadPipeline{
		fileMeta:      s.fileMeta,
		binaryStorage: s.binaryStorage,
		jobs:          s.jobs,
	}

	selectedFiles := selectedFilesOf(tor)

	imported := make([]domain.TorrentImportedFile, 0, len(selectedFiles))
	succeeded := 0
	for _, file := range selectedFiles {
		entry := s.importOneFile(ctx, pipeline, row, permissions, file.Path())
		if entry.Status == domain.TorrentImportedFileStatusOk {
			succeeded++
		}
		imported = append(imported, entry)
	}

	encoded, err := domain.EncodeTorrentImportedFiles(imported)
	if err != nil {
		return rerrors.Wrap(err, "error encoding imported files")
	}

	err = s.torrentStorage.SetImportedFiles(ctx, row.Id, encoded)
	if err != nil {
		return rerrors.Wrap(err, "error saving imported files")
	}

	if succeeded == 0 {
		setErr := s.torrentStorage.SetError(ctx, row.Id, "no files could be imported")
		if setErr != nil {
			return rerrors.Wrap(setErr, "error saving torrent import error")
		}

		statusErr := s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusFailed)
		if statusErr != nil {
			return rerrors.Wrap(statusErr, "error marking torrent job failed")
		}

		s.releaseTorrent(ctx, row)

		return nil
	}

	if s.cfg.SeedAfterComplete {
		// Seeding keeps the torrent registered and its scratch data on disk.
		// No seed-time or ratio cap is enforced yet.
		statusErr := s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusSeeding)
		if statusErr != nil {
			return rerrors.Wrap(statusErr, "error marking torrent job seeding")
		}

		return nil
	}

	err = s.torrentStorage.UpdateStatus(ctx, row.Id, domain.TorrentDownloadStatusDone)
	if err != nil {
		return rerrors.Wrap(err, "error marking torrent job done")
	}

	s.releaseTorrent(ctx, row)

	return nil
}

// importOneFile lands a single torrent file in the owner's storage, returning
// the outcome to record on the job. A per-file failure is captured rather than
// aborting the whole import.
func (s *TorrentService) importOneFile(
	ctx context.Context,
	pipeline uploadPipeline,
	row domain.TorrentDownload,
	permissions domain.UserPermissions,
	torrentPath string,
) domain.TorrentImportedFile {
	entry := domain.TorrentImportedFile{
		TorrentPath: torrentPath,
		Status:      domain.TorrentImportedFileStatusFailed,
	}

	diskPath, err := s.resolveTorrentFilePath(torrentPath)
	if err != nil {
		entry.Error = err.Error()
		return entry
	}

	folderRelDir, err := torrentImportFolder(row.FolderName, torrentPath)
	if err != nil {
		entry.Error = rerrors.Wrap(err, "error resolving torrent file folder").Error()
		return entry
	}

	src, err := os.Open(diskPath)
	if err != nil {
		entry.Error = rerrors.Wrap(err, "error opening downloaded torrent file").Error()
		return entry
	}
	defer utils.CloseWithLog(src, diskPath)

	uploadReq := uploadRequest{
		UserId:              row.UserId,
		FileNameWithExt:     path.Base(torrentPath),
		FolderRelDir:        folderRelDir,
		Content:             src,
		MaxSongSizeBytes:    permissions.MaxSongSizeBytes,
		MaxTotalUploadBytes: permissions.MaxTotalUploadBytes,
	}

	fileId, filePath, err := pipeline.store(ctx, uploadReq)
	if err != nil {
		entry.Error = err.Error()
		return entry
	}

	entry.FileId = fileId
	entry.FilePath = filePath
	entry.Status = domain.TorrentImportedFileStatusOk
	entry.Error = ""

	return entry
}

// torrentImportFolder returns the user-relative folder a torrent file lands in:
// the job folder (rootFolder, already sanitized; may be empty) followed by the
// file's own directories inside the torrent, each validated as a single
// path segment.
func torrentImportFolder(rootFolder string, torrentPath string) (string, error) {
	segments := []string{rootFolder}

	torrentDir := path.Dir(torrentPath)
	if torrentDir != "." {
		for _, segment := range strings.Split(torrentDir, "/") {
			sanitized, err := utils.SanitizeFolderName(segment)
			if err != nil {
				return "", rerrors.Wrap(err, "unsafe torrent directory name")
			}

			segments = append(segments, sanitized)
		}
	}

	return path.Join(segments...), nil
}

// resolveTorrentFilePath maps a torrent-relative file path to its location in
// the scratch download dir, rejecting anything that would escape it.
func (s *TorrentService) resolveTorrentFilePath(torrentPath string) (string, error) {
	absDownloadDir, err := filepath.Abs(s.cfg.DownloadDir)
	if err != nil {
		return "", rerrors.Wrap(err, "error resolving torrent download dir")
	}

	candidate := filepath.Join(absDownloadDir, filepath.FromSlash(torrentPath))
	if !isWithinDir(absDownloadDir, candidate) {
		return "", rerrors.Wrap(errTorrentFilePathEscapesTheDownloadDir)
	}

	return candidate, nil
}

// lookupTorrent finds a registered torrent by its hex info hash.
func (s *TorrentService) lookupTorrent(infoHash string) (*torrent.Torrent, bool) {
	var hash metainfo.Hash

	err := hash.FromHexString(infoHash)
	if err != nil {
		return nil, false
	}

	return s.torrentClient.Torrent(hash)
}

// releaseTorrent drops a torrent from the client and removes its scratch
// directory, unless another user still has an active job on the same info
// hash (the client shares one torrent per info hash). Best-effort: failures
// are logged, never surfaced, since the job's own state is already final.
func (s *TorrentService) releaseTorrent(ctx context.Context, row domain.TorrentDownload) {
	if s.torrentClient == nil {
		return
	}

	stillWanted, err := s.hasOtherActiveJobs(ctx, row)
	if err != nil {
		log.Warn(ctx).Err(err).Int64("job_id", row.Id).Msg("could not check for other active torrent jobs")
		return
	}
	if stillWanted {
		return
	}

	tor, ok := s.lookupTorrent(row.InfoHash)
	if ok {
		tor.Drop()
	}

	scratchPath, err := torrentScratchPath(s.cfg.DownloadDir, row.TorrentName)
	if err != nil {
		log.Warn(ctx).Err(err).Int64("job_id", row.Id).Msg("could not resolve torrent scratch path")
		return
	}

	err = os.RemoveAll(scratchPath)
	if err != nil {
		log.Warn(ctx).Err(err).Str("path", scratchPath).Msg("could not remove torrent scratch dir")
	}
}

// hasOtherActiveJobs reports whether some other job still needs the same
// underlying torrent.
func (s *TorrentService) hasOtherActiveJobs(ctx context.Context, row domain.TorrentDownload) (bool, error) {
	rows, err := s.torrentStorage.ListActive(ctx)
	if err != nil {
		return false, rerrors.Wrap(err, "error listing active torrent downloads")
	}

	for _, other := range rows {
		if other.Id == row.Id {
			continue
		}
		if other.InfoHash == row.InfoHash {
			return true, nil
		}
	}

	return false, nil
}

// isWithinDir reports whether candidate lives inside dir.
func isWithinDir(dir string, candidate string) bool {
	rel, err := filepath.Rel(dir, candidate)
	if err != nil {
		return false
	}

	if rel == "." || rel == ".." {
		return false
	}

	return !hasParentPrefix(rel)
}

// hasParentPrefix reports whether a relative path starts by walking upwards.
func hasParentPrefix(rel string) bool {
	prefix := ".." + string(filepath.Separator)
	return len(rel) >= len(prefix) && rel[:len(prefix)] == prefix
}

// SetBroadcaster injects the broadcaster into the service. Called once during
// app initialization after the background task is created.
func (s *TorrentService) SetBroadcaster(b torrentBroadcaster) {
	s.broadcaster = b
}

// WatchJobs returns a channel that sends updates for the caller's torrent jobs,
// optionally filtered by folder_name. It immediately sends the caller's current
// jobs, then streams updates as they occur.
func (s *TorrentService) WatchJobs(ctx context.Context, folderName string, limit int32) (chan domain.TorrentDownload, error) {
	uCtx, ok := user_context.GetUserContext(ctx)
	if !ok {
		return nil, rerrors.Wrap(user_errors.ErrUnauthenticated)
	}

	rows, err := s.torrentStorage.ListByUser(ctx, uCtx.UserId, folderName)
	if err != nil {
		return nil, rerrors.Wrap(err, "error listing torrent jobs")
	}

	ch := make(chan domain.TorrentDownload, 10)
	go func() {
		var sent int32
		for _, row := range rows {
			if limit > 0 && sent >= limit {
				break
			}
			select {
			case ch <- row:
				sent++
			case <-ctx.Done():
				close(ch)
				return
			}
		}

		if s.broadcaster == nil {
			close(ch)
			return
		}

		subCh := s.broadcaster.Subscribe(uCtx.UserId)
		defer s.broadcaster.Unsubscribe(uCtx.UserId, subCh)

		for {
			select {
			case job, ok := <-subCh:
				if !ok {
					close(ch)
					return
				}

				if folderName != "" && job.FolderName != folderName {
					continue
				}

				select {
				case ch <- job:
				case <-ctx.Done():
					close(ch)
					return
				}
			case <-ctx.Done():
				close(ch)
				return
			}
		}
	}()

	return ch, nil
}
