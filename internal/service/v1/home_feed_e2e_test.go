package v1

import (
	"context"
	"database/sql"
	"fmt"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage/pg"
)

const (
	feedTestPageLimit = uint64(100000)
	feedKindPlaylist  = "PLAYLIST"
	feedKindSingle    = "SINGLE"
)

// Fixture days sit in 2001 so they never collide with days of real rows in the dev database.
var (
	feedTestPrivateOnlyDay = time.Date(2001, 3, 1, 12, 0, 0, 0, time.UTC)
	feedTestPublicDay      = time.Date(2001, 3, 2, 12, 0, 0, 0, time.UTC)
	feedTestBothDay        = time.Date(2001, 3, 3, 12, 0, 0, 0, time.UTC)
	feedTestSingleDay      = time.Date(2001, 3, 4, 12, 0, 0, 0, time.UTC)
)

// homeFeedFixture writes committed rows (the feed reads playlist artists while iterating playlist rows,
// which a single transaction connection cannot interleave) and deletes everything it created on cleanup.
type homeFeedFixture struct {
	db      *sql.DB
	service *HomeService
	userId  int64
}

func newHomeFeedFixture(t *testing.T) *homeFeedFixture {
	t.Helper()

	db := openHomeFeedTestDb(t)

	userId := insertHomeFeedTestUser(t, db)

	fx := &homeFeedFixture{
		db:      db,
		service: NewHomeService(pg.NewStorage(db)),
		userId:  userId,
	}
	t.Cleanup(fx.cleanup)

	return fx
}

func openHomeFeedTestDb(t *testing.T) *sql.DB {
	t.Helper()

	db, err := sql.Open("postgres", torrentImportTestDSN)
	if err != nil {
		t.Skipf("skipping: cannot open connection to test postgres: %v", err)
	}

	err = db.PingContext(context.Background())
	if err != nil {
		_ = db.Close()
		t.Skipf("skipping: dev postgres at %q is not reachable: %v", torrentImportTestDSN, err)
	}

	t.Cleanup(func() {
		_ = db.Close()
	})

	return db
}

func insertHomeFeedTestUser(t *testing.T, db *sql.DB) int64 {
	t.Helper()

	var userId int64
	err := db.QueryRowContext(
		context.Background(),
		"INSERT INTO users (username) VALUES ($1) RETURNING id",
		"home-feed-user-"+uuid.NewString(),
	).Scan(&userId)
	require.NoError(t, err)

	return userId
}

func (fx *homeFeedFixture) cleanup() {
	ctx := context.Background()

	statements := []string{
		"DELETE FROM playlist_songs WHERE playlist_uuid IN (SELECT uuid FROM playlists WHERE owner_id = $1)",
		"DELETE FROM playlists WHERE owner_id = $1",
		"DELETE FROM files_meta WHERE added_by_id = $1",
		"DELETE FROM users WHERE id = $1",
	}

	for _, statement := range statements {
		_, _ = fx.db.ExecContext(ctx, statement, fx.userId)
	}
}

func (fx *homeFeedFixture) insertSong(t *testing.T, createdAt time.Time) int64 {
	t.Helper()

	ctx := context.Background()

	var fileId int64
	err := fx.db.QueryRowContext(
		ctx,
		"INSERT INTO files_meta (file_path, duration_sec, added_by_id, size_bytes) VALUES ($1, 1, $2, 1) RETURNING id",
		"feed-test/"+uuid.NewString()+".mp3",
		fx.userId,
	).Scan(&fileId)
	require.NoError(t, err)

	var songId int64
	err = fx.db.QueryRowContext(
		ctx,
		"INSERT INTO songs (file_id, title, created_at) VALUES ($1, $2, $3) RETURNING id",
		fileId,
		"feed-test-song-"+uuid.NewString(),
		createdAt,
	).Scan(&songId)
	require.NoError(t, err)

	return songId
}

func (fx *homeFeedFixture) insertPlaylist(t *testing.T, isPublic bool, kind string, createdAt time.Time) string {
	t.Helper()

	var playlistUuid string
	err := fx.db.QueryRowContext(
		context.Background(),
		"INSERT INTO playlists (name, is_public, owner_id, created_at, kind) VALUES ($1, $2, $3, $4, $5::playlist_kind) "+
			"RETURNING uuid",
		"feed-test-playlist-"+uuid.NewString(),
		isPublic,
		fx.userId,
		createdAt,
		kind,
	).Scan(&playlistUuid)
	require.NoError(t, err)

	return playlistUuid
}

func (fx *homeFeedFixture) addToPlaylist(t *testing.T, playlistUuid string, songId int64) {
	t.Helper()

	_, err := fx.db.ExecContext(
		context.Background(),
		"INSERT INTO playlist_songs (playlist_uuid, song_id, order_number) VALUES ($1, $2, 1)",
		playlistUuid,
		songId,
	)
	require.NoError(t, err)
}

func (fx *homeFeedFixture) getFeed(t *testing.T) domain.GetFeedResult {
	t.Helper()

	req := domain.GetFeedRequest{Limit: feedTestPageLimit}

	result, err := fx.service.GetFeed(context.Background(), req)
	require.NoError(t, err)

	return result
}

func feedSongIds(result domain.GetFeedResult) []int64 {
	var ids []int64
	for _, day := range result.Days {
		for _, song := range day.SongsAdded {
			ids = append(ids, song.Id)
		}
	}

	return ids
}

func feedDayKeys(result domain.GetFeedResult) []string {
	keys := make([]string, 0, len(result.Days))
	for _, day := range result.Days {
		keys = append(keys, day.Date.UTC().Format(feedDayKeyLayout))
	}

	return keys
}

func Test_HomeFeed_SongOnlyInPrivatePlaylistIsHidden(t *testing.T) {
	fx := newHomeFeedFixture(t)

	privatePlaylist := fx.insertPlaylist(t, false, feedKindPlaylist, feedTestPrivateOnlyDay)
	inPrivate := fx.insertSong(t, feedTestPrivateOnlyDay)
	fx.addToPlaylist(t, privatePlaylist, inPrivate)
	orphan := fx.insertSong(t, feedTestPrivateOnlyDay)

	result := fx.getFeed(t)

	ids := feedSongIds(result)
	require.NotContains(t, ids, inPrivate)
	require.NotContains(t, ids, orphan)
}

func Test_HomeFeed_SongInPublicPlaylistIsShown(t *testing.T) {
	fx := newHomeFeedFixture(t)

	publicPlaylist := fx.insertPlaylist(t, true, feedKindPlaylist, feedTestPublicDay)
	songId := fx.insertSong(t, feedTestPublicDay)
	fx.addToPlaylist(t, publicPlaylist, songId)

	result := fx.getFeed(t)

	require.Contains(t, feedSongIds(result), songId)
}

func Test_HomeFeed_SongInPrivateAndPublicPlaylistsShownOnce(t *testing.T) {
	fx := newHomeFeedFixture(t)

	privatePlaylist := fx.insertPlaylist(t, false, feedKindPlaylist, feedTestBothDay)
	publicPlaylist := fx.insertPlaylist(t, true, feedKindPlaylist, feedTestBothDay)
	songId := fx.insertSong(t, feedTestBothDay)
	fx.addToPlaylist(t, privatePlaylist, songId)
	fx.addToPlaylist(t, publicPlaylist, songId)

	result := fx.getFeed(t)

	occurrences := 0
	for _, id := range feedSongIds(result) {
		if id == songId {
			occurrences++
		}
	}
	require.Equal(t, 1, occurrences)
}

func Test_HomeFeed_PublicSingleIsShownPrivateSingleIsHidden(t *testing.T) {
	fx := newHomeFeedFixture(t)

	publicSingle := fx.insertPlaylist(t, true, feedKindSingle, feedTestSingleDay)
	publicSong := fx.insertSong(t, feedTestSingleDay)
	fx.addToPlaylist(t, publicSingle, publicSong)

	privateSingle := fx.insertPlaylist(t, false, feedKindSingle, feedTestSingleDay)
	privateSong := fx.insertSong(t, feedTestSingleDay)
	fx.addToPlaylist(t, privateSingle, privateSong)

	result := fx.getFeed(t)

	ids := feedSongIds(result)
	require.Contains(t, ids, publicSong)
	require.NotContains(t, ids, privateSong)
}

func Test_HomeFeed_DayWithOnlyHiddenContentIsNotCounted(t *testing.T) {
	fx := newHomeFeedFixture(t)

	privatePlaylist := fx.insertPlaylist(t, false, feedKindPlaylist, feedTestPrivateOnlyDay)
	inPrivate := fx.insertSong(t, feedTestPrivateOnlyDay)
	fx.addToPlaylist(t, privatePlaylist, inPrivate)
	fx.insertSong(t, feedTestPrivateOnlyDay)

	result := fx.getFeed(t)

	hiddenDayKey := feedTestPrivateOnlyDay.Format(feedDayKeyLayout)
	require.NotContains(t, feedDayKeys(result), hiddenDayKey, fmt.Sprintf("day %s must not be listed", hiddenDayKey))
	require.Equal(t, uint32(len(result.Days)), result.TotalDays)
}
