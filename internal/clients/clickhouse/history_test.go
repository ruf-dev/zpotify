package clickhouse_test

import (
	"context"
	"io"
	"net/http"
	"net/http/httptest"
	"strconv"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"

	clickhouse "go.zpotify.ru/zpotify/internal/clients/clickhouse"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
)

func Test_ListPlaybackHistory_QueryAndParsing(t *testing.T) {
	sessionOne := "11111111-1111-1111-1111-111111111111"
	sessionTwo := "22222222-2222-2222-2222-222222222222"
	reporterId := "33333333-3333-3333-3333-333333333333"
	occurredMs := time.Date(2026, 12, 31, 12, 0, 0, 123000000, time.UTC).UnixMilli()

	bodyText := `{"session_id":"` + sessionOne + `","reporter_id":"` + reporterId + `","song_id":"101","file_id":202,` +
		`"song_title":"Track One","artist_names":"Artist One","end_reason":"completed","client_type":"desktop",` +
		`"listened_ms":"45000","position_ms":45000,"occurred_ms":"` + jsonInt(occurredMs) + `"}` + "\n" +
		`{"session_id":"` + sessionTwo + `","reporter_id":"` + reporterId + `","song_id":102,"file_id":"203",` +
		`"song_title":"Track Two","artist_names":"Artist Two","end_reason":"track_changed","client_type":"web",` +
		`"listened_ms":12000,"position_ms":"12000","occurred_ms":` + jsonInt(occurredMs-5000) + `}` + "\n"

	var capturedBody string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		raw, err := io.ReadAll(r.Body)
		require.NoError(t, err)
		capturedBody = string(raw)
		user, pass, hasAuth := r.BasicAuth()
		require.True(t, hasAuth)
		require.Equal(t, "chuser", user)
		require.Equal(t, "chpass", pass)
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(bodyText))
	}))
	defer server.Close()

	sink, err := clickhouse.New(clickhouse.Config{
		Url:      server.URL,
		Database: "custom_analytics",
		Table:    "custom_history",
		User:     "chuser",
		Password: "chpass",
		Timeout:  time.Second,
	}, server.Client())
	require.NoError(t, err)

	cursorUuid := uuid.MustParse("44444444-4444-4444-4444-444444444444")
	cursor := &v1.PlaybackHistoryCursor{OccurredMs: occurredMs, SessionId: cursorUuid.String()}
	items, err := sink.ListPlaybackHistory(context.Background(), 777, 5, cursor)
	require.NoError(t, err)

	require.Contains(t, capturedBody, "FROM custom_analytics.custom_history FINAL")
	require.Contains(t, capturedBody, "WHERE user_id = 777")
	require.Contains(t, capturedBody, "AND (toUnixTimestamp64Milli(occurred_at), session_id) < ("+jsonInt(occurredMs)+", toUUID('"+cursorUuid.String()+"'))")
	require.Contains(t, capturedBody, "ORDER BY occurred_at DESC, session_id DESC LIMIT 6 FORMAT JSONEachRow")

	require.Len(t, items, 2)
	require.Equal(t, sessionOne, items[0].SessionId)
	require.Equal(t, reporterId, items[0].ReporterId)
	require.EqualValues(t, 101, items[0].SongId)
	require.EqualValues(t, 202, items[0].FileId)
	require.EqualValues(t, 45000, items[0].ListenedMs)
	require.EqualValues(t, 45000, items[0].PositionMs)
	require.Equal(t, domain.PlaybackClientTypeDesktop, items[0].ClientType)
	require.Equal(t, domain.PlaybackEndReasonCompleted, items[0].EndReason)
	require.Equal(t, time.UnixMilli(occurredMs).UTC(), items[0].OccurredAt)
	require.Equal(t, domain.PlaybackClientTypeWeb, items[1].ClientType)
	require.Equal(t, domain.PlaybackEndReasonTrackChanged, items[1].EndReason)
}

func Test_ListPlaybackHistory_RejectsInvalidCursorBeforeHttp(t *testing.T) {
	calls := 0
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		_, _ = w.Write([]byte(""))
	}))
	defer server.Close()

	sink, err := clickhouse.New(clickhouse.Config{
		Url:      server.URL,
		Database: "db1",
		Table:    "table1",
		Timeout:  time.Second,
	}, server.Client())
	require.NoError(t, err)

	cases := []*v1.PlaybackHistoryCursor{
		{OccurredMs: -10, SessionId: uuid.NewString()},
		{OccurredMs: 0, SessionId: uuid.NewString()},
		{OccurredMs: 12345, SessionId: "not-a-uuid"},
		{OccurredMs: 12345, SessionId: "') OR 1=1 --"},
	}
	for _, cursor := range cases {
		_, err := sink.ListPlaybackHistory(context.Background(), 1, 10, cursor)
		require.ErrorIs(t, err, service_errors.ErrPlaybackHistoryBadCursor)
	}
	require.Equal(t, 0, calls)
}

func jsonInt(value int64) string {
	return strconv.FormatInt(value, 10)
}
