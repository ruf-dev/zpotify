package pg

import (
	"database/sql"
	"errors"
	"fmt"

	"github.com/lib/pq"
	"github.com/rs/zerolog/log"
	"go.redsock.ru/rerrors"
	"go.redsock.ru/toolbox/closer"
	"google.golang.org/genproto/googleapis/rpc/errdetails"

	"go.zpotify.ru/zpotify/internal/storage"
	"go.zpotify.ru/zpotify/internal/storage/tx_manager"
)

type dataStorage struct {
	telegramIdentityStorage *TelegramIdentityStorage
	zpotifyIdentityStorage  *ZpotifyIdentityStorage

	sessionStorage *SessionStorage

	userStorage         *UserStorage
	userSettingsStorage *UserSettingsStorage

	songsStorage            *SongsStorage
	playlistStorage         *PlaylistStorage
	artistStorage           *ArtistsStorage
	fileMetaStorage         *FileMetaStorage
	storagesStorage         *StoragesStorage
	jobsStorage             *jobsStorage
	featureFlagsStorage     *FeatureFlagsStorage
	homeStorage             *HomeStorage
	notificationStorage     *NotificationStorage
	searchHistoryStorage    *SearchHistoryStorage
	torrentDownloadsStorage *TorrentDownloadsStorage
	torrentCacheStorage     *TorrentCacheStorage

	conn *sql.DB
}

func NewStorage(conn *sql.DB) storage.Storage {
	playlistStorage := NewPlaylistStorage(conn)

	return &dataStorage{
		telegramIdentityStorage: NewTelegramIdentityStorage(conn),
		zpotifyIdentityStorage:  NewZpotifyIdentityStorage(conn),
		sessionStorage:          NewSessionStorage(conn),
		userStorage:             NewUserStorage(conn),
		userSettingsStorage:     NewUserSettingsStorage(conn),
		songsStorage:            NewSongStorage(conn),
		playlistStorage:         playlistStorage,
		artistStorage:           NewArtistsStorage(conn),
		fileMetaStorage:         NewFileMetaStorage(conn),
		storagesStorage:         NewStoragesStorage(conn),
		jobsStorage:             newJobsStorage(conn),
		featureFlagsStorage:     NewFeatureFlagsStorage(conn),
		homeStorage:             NewHomeStorage(conn, playlistStorage),
		notificationStorage:     NewNotificationStorage(conn),
		searchHistoryStorage:    NewSearchHistoryStorage(conn),
		torrentDownloadsStorage: NewTorrentDownloadsStorage(conn),
		torrentCacheStorage:     NewTorrentCacheStorage(conn),
		conn:                    conn,
	}
}

func (d *dataStorage) TelegramIdentity() storage.TelegramIdentityStorage {
	return d.telegramIdentityStorage
}

func (d *dataStorage) ZpotifyIdentity() storage.ZpotifyIdentityStorage {
	return d.zpotifyIdentityStorage
}

func (d *dataStorage) SessionStorage() storage.SessionStorage {
	return d.sessionStorage
}

func (d *dataStorage) User() storage.UserStorage {
	return d.userStorage
}

func (d *dataStorage) UserSettings() storage.UserSettingsStorage {
	return d.userSettingsStorage
}

func (d *dataStorage) SongsStorage() storage.SongStorage {
	return d.songsStorage
}

func (d *dataStorage) PlaylistStorage() storage.PlaylistStorage {
	return d.playlistStorage
}

func (d *dataStorage) ArtistStorage() storage.ArtistStorage {
	return d.artistStorage
}

func (d *dataStorage) FileMeta() storage.FileMetaStorage {
	return d.fileMetaStorage
}

func (d *dataStorage) Storages() storage.StoragesStorage {
	return d.storagesStorage
}

func (d *dataStorage) Jobs() storage.JobStorage {
	return d.jobsStorage
}

func (d *dataStorage) FeatureFlags() storage.FeatureFlagsStorage {
	return d.featureFlagsStorage
}

func (d *dataStorage) Home() storage.HomeStorage {
	return d.homeStorage
}

func (d *dataStorage) Notification() storage.NotificationStorage {
	return d.notificationStorage
}

func (d *dataStorage) SearchHistory() storage.SearchHistoryStorage {
	return d.searchHistoryStorage
}

func (d *dataStorage) TorrentDownloads() storage.TorrentDownloadStorage {
	return d.torrentDownloadsStorage
}

func (d *dataStorage) TorrentCache() storage.TorrentCacheStorage {
	return d.torrentCacheStorage
}

func (d *dataStorage) TxManager() *tx_manager.TxManager {
	return tx_manager.New(d.conn)
}

type wrapperOpt func(e error) error

func wrapPgErr(err error, opt ...wrapperOpt) error {
	if errors.Is(err, sql.ErrNoRows) {
		return storage.ErrNotFound
	}

	pgErr := &pq.Error{}
	if !errors.As(err, &pgErr) {
		return err
	}

	switch pgErr.Code {
	case "23505":
		err = storage.ErrAlreadyExists
	}

	for _, o := range opt {
		err = o(err)
	}

	return err
}

func closeRowScanner(s closer.Closable) {
	err := s()
	if err != nil {
		log.Err(err).
			Msg("error closing row scanner")
	}
}

func withEntityInfo(entityType string, entityIdentifier any) wrapperOpt {
	return func(e error) error {
		return rerrors.Wrap(e, &errdetails.ErrorInfo{
			Reason: e.Error(),
			Domain: "storage",
			Metadata: map[string]string{
				"entity_type": entityType,
				"entity_id":   fmt.Sprint(entityIdentifier),
			},
		})
	}
}
