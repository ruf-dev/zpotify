package storage

import (
	"context"
	"database/sql"
	"io"
	"time"

	"github.com/google/uuid"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage/pg/generated/songs_q"
	"go.zpotify.ru/zpotify/internal/storage/tx_manager"
)

type Storage interface {
	TelegramIdentity() TelegramIdentityStorage
	ZpotifyIdentity() ZpotifyIdentityStorage

	SessionStorage() SessionStorage

	User() UserStorage
	UserSettings() UserSettingsStorage

	SongsStorage() SongStorage
	PlaylistStorage() PlaylistStorage
	ArtistStorage() ArtistStorage
	FileMeta() FileMetaStorage
	Storages() StoragesStorage
	Jobs() JobStorage
	FeatureFlags() FeatureFlagsStorage
	Home() HomeStorage
	Notification() NotificationStorage
	SearchHistory() SearchHistoryStorage
	TorrentDownloads() TorrentDownloadStorage
	TorrentCache() TorrentCacheStorage

	TxManager() *tx_manager.TxManager
}

// StorageRow is a storages row with its config blob left encrypted; the
// service layer owns encryption and decoding.
type StorageRow struct {
	Uuid        uuid.UUID
	Name        string
	Kind        domain.StorageKind
	ConfigEnc   []byte
	IsDefault   bool
	OwnerUserId *int64
	QuotaBytes  *int64
	UsedBytes   int64
}

// ContentStorage - one concrete place where file bytes live (local disk, S3 bucket, WebDAV, Google Drive).
type ContentStorage interface {
	Put(ctx context.Context, path string, content io.Reader) error
	Get(ctx context.Context, path string) (io.ReadCloser, error)
	// Copy - copies within this storage.
	Copy(ctx context.Context, fromPath, toPath string) error
	// Delete - idempotent.
	Delete(ctx context.Context, path string) error
	// Resolve - returns ErrNotRemote for local storage.
	Resolve(ctx context.Context, path string) (domain.RemoteTarget, error)
	// Probe - write+read+delete probe for admin Test.
	Probe(ctx context.Context) error
}

// StorageRegistry resolves a ContentStorage by storages.id; builds and caches providers.
type StorageRegistry interface {
	Get(ctx context.Context, storageId uuid.UUID) (ContentStorage, error)
	Default(ctx context.Context) (uuid.UUID, ContentStorage, error)
	Invalidate(storageId uuid.UUID)
	// Transfer - same id means Copy, otherwise Get + Put stream.
	Transfer(ctx context.Context, fromId uuid.UUID, fromPath string, toId uuid.UUID, toPath string) error
}

type StoragesStorage interface {
	WithTx(tx *sql.Tx) StoragesStorage

	// List - includes UsedBytes.
	List(ctx context.Context) ([]StorageRow, error)
	Get(ctx context.Context, id uuid.UUID) (sql.Null[StorageRow], error)
	GetDefault(ctx context.Context) (StorageRow, error)
	Create(ctx context.Context, name string, kind domain.StorageKind, configEnc []byte) (StorageRow, error)
	Update(ctx context.Context, id uuid.UUID, name string, configEnc []byte) error
	Delete(ctx context.Context, id uuid.UUID) error
	// SetDefault - clears the previous default and sets the new one; callers wrap it in a transaction.
	SetDefault(ctx context.Context, id uuid.UUID) error
	CountFiles(ctx context.Context, id uuid.UUID) (int64, error)
	GetUsedBytes(ctx context.Context, id uuid.UUID) (int64, error)
}

type FeatureFlagsStorage interface {
	WithTx(tx *sql.Tx) FeatureFlagsStorage

	GetAll(ctx context.Context) ([]domain.FeatureFlag, error)
}

type TelegramIdentityStorage interface {
	WithTx(tx *sql.Tx) TelegramIdentityStorage
	Upsert(ctx context.Context, tgId int64, userId int64, login string) (int64, error)
	GetByTgId(ctx context.Context, tgId int64) (domain.TelegramIdentity, error)
	GetByTgIdTx(ctx context.Context, tgId int64) (sql.Null[domain.TelegramIdentity], error)
	GetByUserId(ctx context.Context, userId int64) (domain.TelegramIdentity, error)
}

type ZpotifyIdentityStorage interface {
	WithTx(tx *sql.Tx) ZpotifyIdentityStorage
	GetByLogoPass(ctx context.Context, login string, password string) (domain.ZpotifyIdentity, error)
}

type UserStorage interface {
	WithTx(tx *sql.Tx) UserStorage

	CreateUser(ctx context.Context, username domain.UserBaseInfo) (int64, error)
	GetUserById(ctx context.Context, userId int64) (domain.UserBaseInfo, error)

	SaveSettings(ctx context.Context, id int64, settings domain.UserUiSettings) error
	SavePermissions(ctx context.Context, id int64, permissions domain.UserPermissions) error
	GetPermissionsOnPlaylist(ctx context.Context, userId int64, playlistUuid string) (domain.PlaylistPermissions, error)
	GetPermissions(ctx context.Context, id int64) (domain.UserPermissions, error)

	SetLikedPlaylistId(ctx context.Context, userId int64, playlistUuid string) error
	FollowPlaylist(ctx context.Context, userId int64, playlistUuid string) error
	UnfollowPlaylist(ctx context.Context, userId int64, playlistUuid string) error
}

type FileMetaStorage interface {
	WithTx(tx *sql.Tx) FileMetaStorage

	// Add - saves meta to storage.
	Add(ctx context.Context, file domain.FileMeta) (int64, error)

	Get(ctx context.Context, fileId int64) (domain.FileMeta, error)
	GetBySongId(ctx context.Context, songId int32) (domain.FileMeta, error)
	GetByPath(ctx context.Context, path string) (domain.FileMeta, error)
	GetByHash(ctx context.Context, hash string, userId int64) (domain.FileMeta, error)
	GetTotalSizeByUser(ctx context.Context, userId int64) (int64, error)

	// ExistingIds reports, for each of the given ids, whether its files_meta
	// row still exists - used to annotate stale references (e.g. a torrent
	// job's imported files) without erroring on the ones already deleted.
	ExistingIds(ctx context.Context, ids []int64) (map[int64]bool, error)

	Update(ctx context.Context, fileId int64, file domain.File) error
	// UpdateLocation - moves the file record to another storage and/or path in one statement.
	UpdateLocation(ctx context.Context, fileId int64, storageId uuid.UUID, filePath string) error

	List(ctx context.Context, listReq domain.ListFileMeta) ([]domain.FileMeta, error)
	// SearchImages returns one page of image files matching the request plus the total match count.
	SearchImages(ctx context.Context, req domain.SearchImageFiles) ([]domain.ImageFile, uint64, error)
	Delete(ctx context.Context, fileId int64) error
}

type SessionStorage interface {
	WithTx(tx *sql.Tx) SessionStorage

	Upsert(ctx context.Context, user domain.UserSession) error
	GetByAccessToken(ctx context.Context, accessToken string) (domain.UserSession, error)
	GetByRefreshToken(ctx context.Context, refreshToken string) (domain.UserSession, error)

	Delete(ctx context.Context, tokens ...string) error
	ListByUserId(ctx context.Context, id int64) ([]domain.UserSession, error)

	DeleteExpired(ctx context.Context) error
}

type SongStorage interface {
	WithTx(tx *sql.Tx) SongStorage

	GetById(ctx context.Context, songId int64) (domain.Song, error)
	GetByFileId(ctx context.Context, fileId int64) (domain.Song, error)
	SearchByTitle(ctx context.Context, query string, userId int64, limit, offset uint64) ([]domain.Song, error)

	Create(ctx context.Context, song songs_q.CreateSongParams) (int64, error)
	CreateBatch(ctx context.Context, songs []songs_q.CreateSongParams) ([]int64, error)
	UpdateTitle(ctx context.Context, songId int64, title string) error
	ClearArtists(ctx context.Context, songId int64) error

	AddArtist(ctx context.Context, songId int64, artistUuid string, order int) error

	GetSongTags(ctx context.Context, songId int64) ([]domain.SongTag, error)
	InsertSongTag(ctx context.Context, songId int64, tag domain.SongTag, orderId int) error
	ClearSongTags(ctx context.Context, songId int64) error

	ListByArtist(ctx context.Context, req domain.ListSongsByArtist) ([]domain.Song, error)

	GetTgAudioFileId(ctx context.Context, songId int64) (sql.NullString, error)
	SetTgAudioFileId(ctx context.Context, songId int64, fileId string) error
}

type ArtistStorage interface {
	WithTx(tx *sql.Tx) ArtistStorage

	Return(ctx context.Context, artists []string) ([]domain.ArtistsBase, error)
	List(ctx context.Context, req domain.ListArtists) ([]domain.ArtistsBase, error)
	Get(ctx context.Context, artistUuid string, userId int64) (domain.Artist, error)
	Update(ctx context.Context, params domain.UpdateArtistParams) error
	UpdateAvatarFileId(ctx context.Context, artistUuid string, fileId int64) error
	UpdateBackgroundCoverFileId(ctx context.Context, artistUuid string, fileId int64) error

	LikeArtist(ctx context.Context, userId int64, artistUuid string) error
	UnlikeArtist(ctx context.Context, userId int64, artistUuid string) error

	// Search finds artists by full-text prefix match on name, ranked by relevance.
	Search(ctx context.Context, query string, limit, offset uint64) ([]domain.ArtistSearchResult, error)
}

type PlaylistStorage interface {
	WithTx(tx *sql.Tx) PlaylistStorage

	Create(ctx context.Context, params domain.CreatePlaylistParams, userId int64) (string, error)
	Get(ctx context.Context, userId int64, playlistUuid string) (domain.Playlist, error)
	Update(ctx context.Context, params domain.UpdatePlaylistParams) error

	GetPlaylistArtists(ctx context.Context, playlistUuid string) ([]domain.ArtistsBase, error)
	AddPlaylistArtist(ctx context.Context, playlistUuid, artistUuid string, orderId int) error
	ClearPlaylistArtists(ctx context.Context, playlistUuid string) error
	UpdateCoverFileId(ctx context.Context, playlistUuid string, coverFileId int64) error

	GetAlbumTags(ctx context.Context, playlistUuid string) ([]domain.AlbumTag, error)
	InsertAlbumTag(ctx context.Context, playlistUuid string, tag domain.AlbumTag, orderId int) error
	ClearAlbumTags(ctx context.Context, playlistUuid string) error

	ListSongs(ctx context.Context, r domain.ListSongs) ([]domain.PlaylistSong, error)
	CountSongs(ctx context.Context, r domain.ListSongs) (uint16, error)

	AddSong(ctx context.Context, playlistUuid string, songId int32) error
	RemoveSong(ctx context.Context, playlistUuid string, songId int32) error
	SetSongOrder(ctx context.Context, playlistUuid string, songId int64, orderNum int64) error
	List(ctx context.Context, req domain.ListPlaylists) ([]domain.Playlist, error)
	CountPlaylists(ctx context.Context, req domain.ListPlaylists) (uint32, error)

	GetOwnerAndVisibility(ctx context.Context, playlistUuid string) (ownerId int64, isPublic bool, err error)

	// Search finds playlists/albums by full-text prefix match on name, ranked
	// by relevance. Whether a result is an album or a plain playlist is
	// determined by the caller from PlaylistSearchResult.Artists.
	Search(ctx context.Context, query string, limit, offset uint64) ([]domain.PlaylistSearchResult, error)
}

type HomeStorage interface {
	WithTx(tx *sql.Tx) HomeStorage

	ListFeedDays(ctx context.Context, limit, offset uint64) (days []time.Time, total uint32, err error)
	ListPlaylistsByDays(ctx context.Context, days []time.Time) ([]domain.Playlist, error)
	ListSongsByDays(ctx context.Context, days []time.Time) ([]domain.FeedSong, error)
	ListArtistsByDays(ctx context.Context, days []time.Time) ([]domain.ArtistsBase, error)
}

// NotificationStorage manages notifications and each user's per-notification
// read/consent state (notification_recipients).
type NotificationStorage interface {
	WithTx(tx *sql.Tx) NotificationStorage

	// Create inserts a new notification. It does not snapshot recipients -
	// callers must also call SnapshotRecipients within the same transaction.
	Create(ctx context.Context, title, bodyMarkdown string, requiresConsent bool) (domain.Notification, error)
	// SnapshotRecipients inserts one notification_recipients row per current user
	// for the given notification.
	SnapshotRecipients(ctx context.Context, notificationId int64) error

	List(ctx context.Context, userId int64, limit, offset uint64) ([]domain.Notification, error)
	Count(ctx context.Context, userId int64) (int64, error)
	GetUnreadCount(ctx context.Context, userId int64) (int64, error)

	MarkRead(ctx context.Context, userId, notificationId int64) error
	Consent(ctx context.Context, userId, notificationId int64) error
}

// SearchHistoryStorage manages a user's per-user, FIFO-capped (5 entries)
// list of past search queries, each optionally carrying a "finding" - the
// item clicked after that search.
type SearchHistoryStorage interface {
	WithTx(tx *sql.Tx) SearchHistoryStorage

	// InsertQuery inserts a new search history row for the user. Callers must
	// also call Trim within the same transaction to enforce the 5-entry cap.
	InsertQuery(ctx context.Context, userId int64, query string) (domain.SearchHistoryEntry, error)

	// AttachFinding attaches finding details to the most-recent row matching
	// (userId, query). matched is false if no such row exists, in which case
	// the caller should fall back to InsertQuery with the finding populated.
	AttachFinding(ctx context.Context, userId int64, query string, finding domain.SearchHistoryEntry) (matched bool, err error)

	List(ctx context.Context, userId int64) ([]domain.SearchHistoryEntry, error)

	// Trim deletes rows beyond the 5 most-recent for the user.
	Trim(ctx context.Context, userId int64) error
}

type UserSettingsStorage interface {
	WithTx(tx *sql.Tx) UserSettingsStorage

	GetHomeSegments(ctx context.Context, userId int64) ([]domain.UserHomeSegment, error)
	GetUiSettings(ctx context.Context, userId int64) (domain.UserUiSettings, error)
	SetHomeSegment(ctx context.Context, userId int64, segment domain.UserHomeSegment) error
}

// BinaryFileStorage - describes a provider to store / retrieve actual binary file data.
type BinaryFileStorage interface {
	// SaveToTempFolder - downloads file and stores it to temporary folder
	SaveToTempFolder(ctx context.Context, userId int64, filePath string, content io.Reader) (tempPath string, err error)
	// ListFiles - returns list of files in user's temporary folder
	ListFiles(ctx context.Context, userId int64) (files []string, err error)

	// Move - moves file from one place to another
	Move(ctx context.Context, fromPath string, newPath string) error

	// Copy - copies file from fromPath to toPath; idempotent (overwrites dst if exists)
	Copy(ctx context.Context, fromPath string, toPath string) error

	// Delete - removes a file; idempotent (no error if file does not exist)
	Delete(ctx context.Context, path string) error

	// GetFile - returns file content
	GetFile(ctx context.Context, path string) (io.ReadCloser, error)

	// DeleteTempFile - removes a file from the temporary folder
	DeleteTempFile(ctx context.Context, path string) error
}

const QueueNameGarbageCollector = "garbage_collector"

// GarbageFilePayload is the JSONB payload for garbage_collector queue jobs.
type GarbageFilePayload struct {
	// StorageId - empty for jobs queued before multi-storage; means local disk.
	StorageId string `json:"storage_id,omitempty"`
	FilePath  string `json:"file_path"`
}

const QueueNameAudioParser = "audio_parser"

// AudioParsePayload is the JSONB payload for audio_parser queue jobs.
type AudioParsePayload struct {
	FileId   int64  `json:"file_id"`
	FilePath string `json:"file_path"`
}

// Job is the domain representation of a claimed job row.
type Job struct {
	Id          int64
	QueueName   string
	Payload     []byte
	Attempts    int32
	MaxAttempts int32
}

// JobStorage manages the generic jobs queue.
type JobStorage interface {
	WithTx(tx *sql.Tx) JobStorage

	Enqueue(ctx context.Context, queueName string, payload any, maxAttempts int32) error
	EnqueueGarbageFile(ctx context.Context, storageId uuid.UUID, filePath string) error
	EnqueueAudioParseJob(ctx context.Context, fileId int64, filePath string) error
	Claim(ctx context.Context, queueName string, limit int32) ([]Job, error)
	Complete(ctx context.Context, jobId int64) error
	Fail(ctx context.Context, jobId int64, lastError string, backoffSeconds int32) error
	RequeueStalled(ctx context.Context) error
}

// TorrentDownloadStorage tracks per-torrent download state for the torrent uploader feature.
type TorrentDownloadStorage interface {
	WithTx(tx *sql.Tx) TorrentDownloadStorage

	// Add - inserts a new torrent download row and returns it.
	Add(ctx context.Context, download domain.TorrentDownload) (domain.TorrentDownload, error)

	// Get - returns a torrent download by id, scoped to userId for auth safety.
	Get(ctx context.Context, id int64, userId int64) (domain.TorrentDownload, error)

	// GetByUserAndInfoHash - returns a user's torrent download for the given
	// info hash, if one already exists.
	GetByUserAndInfoHash(ctx context.Context, userId int64, infoHash string) (sql.Null[domain.TorrentDownload], error)

	// ListImportedInfoHashes returns the subset of infoHashes that any user has a non-failed, non-canceled job for.
	ListImportedInfoHashes(ctx context.Context, infoHashes []string) ([]string, error)

	// ListByUser - lists torrent downloads for a user, optionally filtered by folderName
	// (empty folderName returns all folders).
	ListByUser(ctx context.Context, userId int64, folderName string) ([]domain.TorrentDownload, error)

	// ListActive - lists all torrent downloads currently in an active status
	// (queued, downloading, importing), across all users, for the background sync task.
	ListActive(ctx context.Context) ([]domain.TorrentDownload, error)

	// UpdateProgress - updates downloaded/total byte counts and the per-file
	// progress breakdown for a torrent download.
	UpdateProgress(
		ctx context.Context,
		id int64,
		downloadedBytes int64,
		totalBytes int64,
		fileProgress []domain.TorrentFileProgress,
	) error

	// UpdateStatus - updates the status of a torrent download.
	UpdateStatus(ctx context.Context, id int64, status domain.TorrentDownloadStatus) error

	// SetError - marks a torrent download as failed with the given error message.
	SetError(ctx context.Context, id int64, errMsg string) error

	// SetImportedFiles - sets the list of file paths imported from a completed torrent download.
	SetImportedFiles(ctx context.Context, id int64, importedFiles []string) error

	// Delete - deletes a torrent download by id, scoped to userId for auth safety.
	Delete(ctx context.Context, id int64, userId int64) error
}

// TorrentCacheStorage manages the globally shared Prowlarr torrent cache and fetch queue.
type TorrentCacheStorage interface {
	WithTx(tx *sql.Tx) TorrentCacheStorage

	Upsert(ctx context.Context, torrent domain.TorrentCache) (domain.TorrentCache, error)
	SetMagnet(ctx context.Context, id int64, magnetUri string) (domain.TorrentCache, error)
	Get(ctx context.Context, id int64) (domain.TorrentCache, error)
	Search(ctx context.Context, query string) ([]domain.TorrentCache, error)
	ReplaceFiles(ctx context.Context, torrentId int64, files []domain.TorrentCachedFile) error
	EnqueueFetch(ctx context.Context, dedupKey string, torrentId int64) (domain.TorrentFetchJob, error)
	ClaimNextFetch(ctx context.Context) (sql.Null[domain.TorrentFetchJob], error)
	MarkFetchDone(ctx context.Context, id int64) error
	MarkFetchFailed(ctx context.Context, id int64, errMsg string, maxAttempts int32) error
}
