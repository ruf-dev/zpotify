package clickhouse

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/utils"
)

type schemaTransport struct{ statements []string }

func (s *schemaTransport) RoundTrip(req *http.Request) (*http.Response, error) {
	body, err := io.ReadAll(req.Body)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	s.statements = append(s.statements, string(body))
	response := &http.Response{StatusCode: http.StatusOK, Body: io.NopCloser(strings.NewReader("")), Header: make(http.Header)}
	return response, nil
}

func Test_EnsureSchema_UsesConfiguredTable(t *testing.T) {
	transport := &schemaTransport{}
	cfg := Config{Url: "http://example.test", Database: "test_db", Table: "test_table"}
	client := &http.Client{Transport: transport}
	sink, err := New(cfg, client)
	require.NoError(t, err)
	err = sink.EnsureSchema(context.Background())
	require.NoError(t, err)
	require.Len(t, transport.statements, 3)
	require.Contains(t, transport.statements[0], "CREATE DATABASE IF NOT EXISTS test_db")
	require.Contains(t, transport.statements[1], "CREATE TABLE IF NOT EXISTS test_db.test_table")
	require.Contains(t, transport.statements[2], "ALTER TABLE test_db.test_table")
	require.Contains(t, transport.statements[2], "'desktop' = 3")
}

func Test_EnsureSchema_RejectsInvalidIdentifiers(t *testing.T) {
	endpoint, err := url.Parse("http://localhost:18123")
	require.NoError(t, err)

	cases := []struct {
		name     string
		database string
		table    string
	}{
		{"dash in database", "bad-db", "playback_events"},
		{"injection in table", schemaDefaultDatabase, "t; DROP TABLE x"},
		{"empty table", schemaDefaultDatabase, ""},
		{"dot in table", schemaDefaultDatabase, "db.other"},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			sink := &Sink{
				client:   &http.Client{},
				endpoint: endpoint,
				database: tc.database,
				table:    tc.table,
			}
			err := sink.EnsureSchema(context.Background())
			require.ErrorIs(t, err, ErrInvalidConfig)
		})
	}
}

func Test_EnsureSchema_LiveClickhouseCreatesConfiguredTableAndDesktopEnum(t *testing.T) {
	httpClient := &http.Client{Timeout: 5 * time.Second}
	if !liveClickhouseReachable(httpClient) {
		t.Skip("local ClickHouse not reachable on localhost:18123")
	}

	tableName := "playback_events_l2test_" + strings.ReplaceAll(uuid.NewString()[:8], "-", "_")
	cfg := Config{
		Url:      "http://localhost:18123",
		Database: schemaDefaultDatabase,
		Table:    tableName,
		User:     "default",
		Timeout:  5 * time.Second,
	}
	sink, err := New(cfg, httpClient)
	require.NoError(t, err)

	ctx := context.Background()
	qualified := cfg.Database + "." + tableName
	t.Cleanup(func() {
		_, _ = execLiveClickhouse(httpClient, "DROP TABLE IF EXISTS "+qualified)
	})

	legacyDDL := fmt.Sprintf(`CREATE TABLE %s (
		event_id String, reporter_id UUID, session_id UUID, revision UInt32, user_id Int64,
		event_type Enum8('started' = 1, 'progress' = 2, 'finished' = 3),
		song_id Int64, file_id Int64, song_title String, artist_names String, artist_uuids Array(UUID),
		source_type LowCardinality(String), source_id String, listened_ms UInt64, position_ms UInt64, duration_ms UInt64,
		end_reason LowCardinality(String), client_type Enum8('android' = 1, 'web' = 2), client_version LowCardinality(String),
		timezone_offset_minutes Int16, occurred_at DateTime64(3, 'UTC'), received_at DateTime64(3, 'UTC'), schema_version UInt32
	) ENGINE = ReplacingMergeTree(revision) ORDER BY (user_id, session_id)`, qualified)
	_, err = execLiveClickhouse(httpClient, legacyDDL)
	require.NoError(t, err)

	err = sink.EnsureSchema(ctx)
	require.NoError(t, err)
	err = sink.EnsureSchema(ctx)
	require.NoError(t, err)

	now := time.Now().UTC()
	event := domain.PlaybackEvent{
		EventId:      "11111111-1111-1111-1111-111111111111:22222222-2222-2222-2222-222222222222:1",
		ReporterUuid: uuid.MustParse("11111111-1111-1111-1111-111111111111"),
		SessionUuid:  uuid.MustParse("22222222-2222-2222-2222-222222222222"),
		Revision:     1,
		UserId:       987654321,
		Type:         domain.PlaybackEventTypeStarted,
		SongId:       10,
		FileId:       20,
		ClientType:   domain.PlaybackClientTypeDesktop,
		OccurredAt:   now,
		ReceivedAt:   now,
	}
	err = sink.Write(ctx, []domain.PlaybackEvent{event})
	require.NoError(t, err)

	rows, err := execLiveClickhouse(httpClient, "SELECT client_type, event_type FROM "+qualified+" FORMAT JSONEachRow")
	require.NoError(t, err)
	require.Contains(t, string(rows), `"client_type":"desktop"`)
}

func liveClickhouseReachable(client *http.Client) bool {
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, "http://localhost:18123/ping", nil)
	if err != nil {
		return false
	}
	resp, err := client.Do(req) //nolint:bodyclose // closed below
	if err != nil {
		return false
	}
	utils.CloseWithLog(resp.Body, "clickhouse ping body")
	return resp.StatusCode == http.StatusOK
}

func execLiveClickhouse(client *http.Client, query string) ([]byte, error) {
	resp, err := client.Post("http://localhost:18123/", "text/plain", strings.NewReader(query)) //nolint:bodyclose // closed below
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	defer utils.CloseWithLog(resp.Body, "clickhouse exec body")
	body, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	if resp.StatusCode != http.StatusOK {
		return body, rerrors.Wrap(ErrUnexpectedStatus, fmt.Sprintf("status %d", resp.StatusCode))
	}
	return body, nil
}
