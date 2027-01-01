package clickhouse_test

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/clients/clickhouse"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

func Test_SinkWriteBatch(t *testing.T) {
	var requestBody []byte
	var requestQuery string
	var authUser string
	var authPassword string
	handler := http.HandlerFunc(func(writer http.ResponseWriter, request *http.Request) {
		requestQuery = request.URL.RawQuery
		authUser, authPassword, _ = request.BasicAuth()
		requestBody, _ = io.ReadAll(request.Body)
		writer.WriteHeader(http.StatusOK)
	})
	server := httptest.NewServer(handler)
	defer server.Close()

	cfg := newTestConfig(server.URL)
	sink, err := clickhouse.New(cfg, server.Client())
	require.NoError(t, err)
	event := newTestEvent()
	events := []domain.PlaybackEvent{event}
	err = sink.Write(context.Background(), events)
	require.NoError(t, err)

	require.Contains(t, requestQuery, "FORMAT+JSONEachRow")
	require.Contains(t, requestQuery, "zpotify_analytics.playback_events")
	require.Equal(t, "stats", authUser)
	require.Equal(t, "secret", authPassword)

	decoder := json.NewDecoder(bytes.NewReader(requestBody))
	var row map[string]any
	err = decoder.Decode(&row)
	require.NoError(t, err)
	require.Equal(t, event.EventId, row["event_id"])
	require.Equal(t, event.ReporterUuid.String(), row["reporter_id"])
	require.Equal(t, event.SessionUuid.String(), row["session_id"])
	require.Equal(t, float64(event.Revision), row["revision"])
	require.Equal(t, float64(event.UserId), row["user_id"])
	require.Equal(t, "started", row["event_type"])
	require.Equal(t, "favorites", row["source_type"])
	require.Equal(t, "android", row["client_type"])
	require.Equal(t, "2026-12-31 04:05:06.000", row["occurred_at"])
	require.Equal(t, []any{event.ArtistUuids[0].String()}, row["artist_uuids"])
}

func Test_SinkWriteStatusError(t *testing.T) {
	cases := []struct {
		name   string
		status int
		expect error
	}{
		{"bad request is permanent", http.StatusBadRequest, service_errors.ErrPlaybackSinkRejected},
		{"too many requests retries", http.StatusTooManyRequests, clickhouse.ErrUnexpectedStatus},
		{"server error retries", http.StatusInternalServerError, clickhouse.ErrUnexpectedStatus},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			handler := http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
				writer.WriteHeader(tc.status)
			})
			server := httptest.NewServer(handler)
			defer server.Close()

			cfg := newTestConfig(server.URL)
			sink, err := clickhouse.New(cfg, server.Client())
			require.NoError(t, err)
			events := []domain.PlaybackEvent{newTestEvent()}
			err = sink.Write(context.Background(), events)
			require.ErrorIs(t, err, tc.expect)
		})
	}
}

func Test_SinkRejectsInvalidConfig(t *testing.T) {
	cases := []struct {
		name   string
		mutate func(*clickhouse.Config)
	}{
		{"url", func(cfg *clickhouse.Config) { cfg.Url = "://bad" }},
		{"database", func(cfg *clickhouse.Config) { cfg.Database = "bad-name" }},
		{"table", func(cfg *clickhouse.Config) { cfg.Table = "bad-name" }},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			cfg := newTestConfig("http://localhost:18123")
			tc.mutate(&cfg)
			_, err := clickhouse.New(cfg, http.DefaultClient)
			require.Error(t, err)
		})
	}
}

func Test_SinkWriteEmptyBatch(t *testing.T) {
	requests := 0
	handler := http.HandlerFunc(func(writer http.ResponseWriter, _ *http.Request) {
		requests++
		writer.WriteHeader(http.StatusOK)
	})
	server := httptest.NewServer(handler)
	defer server.Close()

	cfg := newTestConfig(server.URL)
	sink, err := clickhouse.New(cfg, server.Client())
	require.NoError(t, err)
	err = sink.Write(context.Background(), nil)
	require.NoError(t, err)
	require.Zero(t, requests)
}

func newTestConfig(endpoint string) clickhouse.Config {
	cfg := clickhouse.Config{
		Url:      endpoint,
		Database: "zpotify_analytics",
		Table:    "playback_events",
		User:     "stats",
		Password: "secret",
		Timeout:  time.Second,
	}
	return cfg
}

func newTestEvent() domain.PlaybackEvent {
	reporterUuid := uuid.MustParse("11111111-1111-1111-1111-111111111111")
	sessionUuid := uuid.MustParse("22222222-2222-2222-2222-222222222222")
	artistUuid := uuid.MustParse("33333333-3333-3333-3333-333333333333")
	event := domain.PlaybackEvent{
		EventId:               reporterUuid.String() + ":" + sessionUuid.String() + ":1",
		ReporterUuid:          reporterUuid,
		SessionUuid:           sessionUuid,
		Revision:              1,
		UserId:                42,
		Type:                  domain.PlaybackEventTypeStarted,
		SongId:                101,
		FileId:                202,
		SongTitle:             "Midnight Signal",
		ArtistNames:           "Neon Echo",
		ArtistUuids:           []uuid.UUID{artistUuid},
		SourceType:            domain.PlaybackSourceTypeFavorites,
		SourceId:              "liked",
		ListenedMs:            1000,
		PositionMs:            2000,
		DurationMs:            3000,
		EndReason:             domain.PlaybackEndReasonTrackChanged,
		ClientType:            domain.PlaybackClientTypeAndroid,
		ClientVersion:         "0.1.0",
		TimezoneOffsetMinutes: 180,
		OccurredAt:            time.Date(2026, 12, 31, 4, 5, 6, 0, time.UTC),
		ReceivedAt:            time.Date(2026, 12, 31, 4, 5, 7, 0, time.UTC),
		SchemaVersion:         1,
	}
	return event
}
