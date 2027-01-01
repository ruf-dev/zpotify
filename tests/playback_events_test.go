package tests

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/utils"
)

const (
	clickhouseE2eUrl = "http://localhost:18123"
	eventsField      = "events"
)

var errClickhouseQuery = rerrors.New("clickhouse query failed")

type playbackE2eResult struct {
	EventId string          `json:"eventId"`
	Status  json.RawMessage `json:"status"`
}

type playbackE2eResponse struct {
	Results []playbackE2eResult `json:"results"`
}

func Test_PlaybackEventsE2E(t *testing.T) {
	client := &http.Client{Timeout: 10 * time.Second}
	if !clickhouseReachable(client) {
		t.Skip("local ClickHouse not reachable on http://localhost:18123, skipping playback e2e")
	}
	bootstrapClickhouseSchema(t, client)

	te := NewTestEnv(t)
	userId, token := te.CreateRegularUser(t)
	t.Cleanup(func() {
		query := fmt.Sprintf("ALTER TABLE zpotify_analytics.playback_events DELETE WHERE user_id = %d SETTINGS mutations_sync = 2", userId)
		_, _ = runClickhouseSQL(client, query)
	})

	eventsUrl := te.BaseUrl + "/api/playback/events"
	unauthStatus, _ := postPlaybackJson(t, client, eventsUrl, "", map[string]any{eventsField: []any{}})
	require.NotEqual(t, http.StatusOK, unauthStatus, "unauthenticated ReportEvents must be rejected")

	reporterId := uuid.NewString()
	sessionId := uuid.NewString()
	now := time.Now().UTC()
	monthStart := time.Date(now.Year(), now.Month(), 1, 0, 0, 10, 0, time.UTC)
	times := []time.Time{monthStart.Add(-10 * time.Second), monthStart.Add(-5 * time.Second), monthStart.Add(10 * time.Second)}
	eventIds := []string{
		fmt.Sprintf("%s:%s:1", reporterId, sessionId),
		fmt.Sprintf("%s:%s:2", reporterId, sessionId),
		fmt.Sprintf("%s:%s:3", reporterId, sessionId),
	}

	makeEvent := func(revision int, eventType, endReason, listenedMs string, occurredAt time.Time) map[string]any {
		m := map[string]any{
			"eventId":               fmt.Sprintf("%s:%s:%d", reporterId, sessionId, revision),
			"reporterId":            reporterId,
			"sessionId":             sessionId,
			"revision":              revision,
			"type":                  eventType,
			"songId":                "101",
			"fileId":                "202",
			"songTitle":             "E2E Track",
			"artistNames":           "E2E Artist",
			"artistUuids":           []string{uuid.NewString()},
			"sourceType":            "PLAYBACK_SOURCE_TYPE_ALBUM",
			"sourceId":              "album-1",
			"listenedMs":            listenedMs,
			"positionMs":            "30000",
			"durationMs":            "180000",
			"endReason":             endReason,
			"clientType":            "PLAYBACK_CLIENT_TYPE_WEB",
			"clientVersion":         "e2e",
			"timezoneOffsetMinutes": 0,
			"occurredAt":            occurredAt.Format(time.RFC3339Nano),
			"schemaVersion":         1,
		}
		return m
	}

	valid := []map[string]any{
		makeEvent(1, "PLAYBACK_EVENT_TYPE_STARTED", "PLAYBACK_END_REASON_UNSPECIFIED", "0", times[0]),
		makeEvent(2, "PLAYBACK_EVENT_TYPE_PROGRESS", "PLAYBACK_END_REASON_UNSPECIFIED", "30000", times[1]),
		makeEvent(3, "PLAYBACK_EVENT_TYPE_FINISHED", "PLAYBACK_END_REASON_COMPLETED", "45000", times[2]),
	}
	invalidEvent := makeEvent(1, "PLAYBACK_EVENT_TYPE_STARTED", "PLAYBACK_END_REASON_UNSPECIFIED", "0", times[0])
	invalidEvent["eventId"] = "not-a-valid-event-id"

	body := map[string]any{eventsField: []any{valid[0], valid[1], valid[2], invalidEvent}}
	status, respBody := postPlaybackJson(t, client, eventsUrl, token, body)
	require.Equal(t, http.StatusOK, status, string(respBody))

	var parsed playbackE2eResponse
	err := json.Unmarshal(respBody, &parsed)
	require.NoError(t, err)
	require.Len(t, parsed.Results, 4)
	statusById := map[string]string{}
	for _, r := range parsed.Results {
		statusById[r.EventId] = playbackStatusName(r.Status)
	}
	require.Equal(t, "accepted", statusById[eventIds[0]])
	require.Equal(t, "accepted", statusById[eventIds[1]])
	require.Equal(t, "accepted", statusById[eventIds[2]])
	require.Equal(t, "rejected", statusById["not-a-valid-event-id"])

	retryBody := map[string]any{eventsField: []any{valid[1]}}
	status, respBody = postPlaybackJson(t, client, eventsUrl, token, retryBody)
	require.Equal(t, http.StatusOK, status, string(respBody))
	err = json.Unmarshal(respBody, &parsed)
	require.NoError(t, err)
	require.Len(t, parsed.Results, 1)
	require.Equal(t, "accepted", playbackStatusName(parsed.Results[0].Status))

	chQuery := fmt.Sprintf(
		"SELECT revision, toString(listened_ms) AS listened_ms, end_reason FROM zpotify_analytics.playback_events FINAL WHERE user_id = %d AND session_id = '%s' ORDER BY revision FORMAT JSONEachRow",
		userId, sessionId,
	)

	var finalRows []map[string]any
	deadline := time.Now().Add(20 * time.Second)
	for time.Now().Before(deadline) {
		out, runErr := runClickhouseSQL(client, chQuery)
		require.NoError(t, runErr)
		finalRows = parseJsonLines(t, out)
		if len(finalRows) == 1 && toInt64(t, finalRows[0]["revision"]) == 3 {
			break
		}
		time.Sleep(250 * time.Millisecond)
	}

	require.Len(t, finalRows, 1, "expected all revisions and retry duplicates to collapse to one row")
	require.EqualValues(t, 3, toInt64(t, finalRows[0]["revision"]))
	require.EqualValues(t, 45000, toInt64(t, finalRows[0]["listened_ms"]))
	require.Equal(t, "completed", finalRows[0]["end_reason"])
}

func clickhouseReachable(client *http.Client) bool {
	ctx, cancel := context.WithTimeout(context.Background(), 1500*time.Millisecond)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, clickhouseE2eUrl+"/ping", nil)
	if err != nil {
		return false
	}
	resp, err := client.Do(req) //nolint:bodyclose // body closed via utils.CloseWithLog below
	if err != nil {
		return false
	}
	utils.CloseWithLog(resp.Body, "clickhouse ping body")
	return resp.StatusCode == http.StatusOK
}

func bootstrapClickhouseSchema(t *testing.T, client *http.Client) {
	t.Helper()
	raw, err := os.ReadFile("../analytics/clickhouse/001_playback_events.sql")
	require.NoError(t, err)
	for _, stmt := range strings.Split(string(raw), ";") {
		stmt = strings.TrimSpace(stmt)
		if stmt == "" {
			continue
		}
		out, runErr := runClickhouseSQL(client, stmt)
		require.NoError(t, runErr, string(out))
	}
}

func runClickhouseSQL(client *http.Client, sqlText string) ([]byte, error) {
	resp, err := client.Post(clickhouseE2eUrl+"/", "text/plain", strings.NewReader(sqlText)) //nolint:bodyclose // body closed via utils.CloseWithLog below
	if err != nil {
		return nil, rerrors.Wrap(err, "error posting clickhouse query")
	}
	defer utils.CloseWithLog(resp.Body, "clickhouse query response")
	body, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, rerrors.Wrap(err, "error reading clickhouse query response")
	}
	if resp.StatusCode != http.StatusOK {
		return body, rerrors.Wrap(errClickhouseQuery, fmt.Sprintf("status %d: %s", resp.StatusCode, strings.TrimSpace(string(body))))
	}
	return body, nil
}

func postPlaybackJson(t *testing.T, client *http.Client, url, token string, payload map[string]any) (int, []byte) {
	t.Helper()
	raw, err := json.Marshal(payload)
	require.NoError(t, err)
	req, err := http.NewRequestWithContext(context.Background(), http.MethodPost, url, bytes.NewReader(raw))
	require.NoError(t, err)
	req.Header.Set("Content-Type", "application/json")
	if token != "" {
		req.Header.Set("Authorization", token)
	}
	resp, err := client.Do(req) //nolint:bodyclose // body closed via utils.CloseWithLog below
	require.NoError(t, err)
	defer utils.CloseWithLog(resp.Body, "playback response body")
	respBody, err := io.ReadAll(resp.Body)
	require.NoError(t, err)
	return resp.StatusCode, respBody
}

func playbackStatusName(raw json.RawMessage) string {
	var s string
	err := json.Unmarshal(raw, &s)
	if err == nil {
		switch s {
		case "PLAYBACK_RESULT_STATUS_ACCEPTED":
			return "accepted"
		case "PLAYBACK_RESULT_STATUS_RETRY_LATER":
			return "retry_later"
		case "PLAYBACK_RESULT_STATUS_REJECTED":
			return "rejected"
		}
	}
	var n float64
	err = json.Unmarshal(raw, &n)
	if err == nil {
		switch int(n) {
		case 1:
			return "accepted"
		case 2:
			return "retry_later"
		case 3:
			return "rejected"
		}
	}
	return string(raw)
}

func parseJsonLines(t *testing.T, raw []byte) []map[string]any {
	t.Helper()
	lines := strings.Split(strings.TrimSpace(string(raw)), "\n")
	if len(lines) == 1 && lines[0] == "" {
		return nil
	}
	rows := make([]map[string]any, 0, len(lines))
	for _, line := range lines {
		var m map[string]any
		err := json.Unmarshal([]byte(line), &m)
		require.NoError(t, err)
		rows = append(rows, m)
	}
	return rows
}

func toInt64(t *testing.T, v any) int64 {
	t.Helper()
	switch n := v.(type) {
	case float64:
		return int64(n)
	case string:
		parsed, err := json.Number(n).Int64()
		require.NoError(t, err)
		return parsed
	default:
		t.Fatalf("unexpected numeric type %T", v)
		return 0
	}
}
