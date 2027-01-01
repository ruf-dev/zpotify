package tests

import (
	"encoding/base64"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/utils"
)

const limitField = "limit"

type historyE2eItem struct {
	SessionId  string          `json:"sessionId"`
	ReporterId string          `json:"reporterId"`
	SongId     json.RawMessage `json:"songId"`
	ClientType json.RawMessage `json:"clientType"`
	ListenedMs json.RawMessage `json:"listenedMs"`
	EndReason  json.RawMessage `json:"endReason"`
}

type historyE2eResponse struct {
	Items         []historyE2eItem `json:"items"`
	NextPageToken string           `json:"nextPageToken"`
}

func Test_PlaybackHistoryE2E(t *testing.T) {
	tcpConn, dialErr := net.DialTimeout("tcp", "localhost:18123", 1500*time.Millisecond)
	if dialErr != nil {
		t.Skip("local ClickHouse TCP localhost:18123 unreachable, skipping playback history e2e")
	}
	utils.CloseWithLog(tcpConn, "clickhouse tcp precheck")

	client := &http.Client{Timeout: 10 * time.Second}
	if !clickhouseReachable(client) {
		t.Skip("local ClickHouse HTTP not reachable on http://localhost:18123, skipping playback history e2e")
	}
	bootstrapClickhouseSchema(t, client)

	te := NewTestEnv(t)
	userA, tokenA := te.CreateRegularUser(t)
	userB, tokenB := te.CreateRegularUser(t)
	t.Cleanup(func() {
		query := fmt.Sprintf("ALTER TABLE zpotify_analytics.playback_events DELETE WHERE user_id = %d OR user_id = %d SETTINGS mutations_sync = 2", userA, userB)
		_, _ = runClickhouseSQL(client, query)
	})

	baseTime := time.Now().UTC().Add(-time.Hour).Truncate(time.Millisecond)
	tA1 := baseTime
	tA2 := baseTime.Add(10 * time.Minute)
	tB1 := tA2.Add(5 * time.Minute)

	reporterA := uuid.NewString()
	reporterB := uuid.NewString()
	sessionA1 := uuid.NewString()
	sessionA2 := uuid.NewString()
	sessionB1 := uuid.NewString()

	eventsA := []map[string]any{
		newHistoryEvent(reporterA, sessionA1, 1, "PLAYBACK_EVENT_TYPE_STARTED", "PLAYBACK_END_REASON_UNSPECIFIED", "0", "PLAYBACK_CLIENT_TYPE_WEB", tA1),
		newHistoryEvent(reporterA, sessionA1, 2, "PLAYBACK_EVENT_TYPE_PROGRESS", "PLAYBACK_END_REASON_UNSPECIFIED", "30000", "PLAYBACK_CLIENT_TYPE_WEB", tA1.Add(10*time.Second)),
		newHistoryEvent(reporterA, sessionA1, 3, "PLAYBACK_EVENT_TYPE_FINISHED", "PLAYBACK_END_REASON_COMPLETED", "45000", "PLAYBACK_CLIENT_TYPE_WEB", tA1.Add(20*time.Second)),
		newHistoryEvent(reporterA, sessionA2, 1, "PLAYBACK_EVENT_TYPE_STARTED", "PLAYBACK_END_REASON_UNSPECIFIED", "0", "PLAYBACK_CLIENT_TYPE_DESKTOP", tA2),
		newHistoryEvent(reporterA, sessionA2, 2, "PLAYBACK_EVENT_TYPE_FINISHED", "PLAYBACK_END_REASON_TRACK_CHANGED", "12000", "PLAYBACK_CLIENT_TYPE_DESKTOP", tA2.Add(5*time.Second)),
	}
	eventsB := []map[string]any{
		newHistoryEvent(reporterB, sessionB1, 1, "PLAYBACK_EVENT_TYPE_FINISHED", "PLAYBACK_END_REASON_COMPLETED", "90000", "PLAYBACK_CLIENT_TYPE_WEB", tB1),
	}

	eventsUrl := te.BaseUrl + "/api/playback/events"
	historyUrl := te.BaseUrl + "/api/playback/history"

	status, body := postPlaybackJson(t, client, eventsUrl, tokenA, map[string]any{eventsField: eventsA})
	require.Equal(t, http.StatusOK, status, string(body))
	status, body = postPlaybackJson(t, client, eventsUrl, tokenB, map[string]any{eventsField: eventsB})
	require.Equal(t, http.StatusOK, status, string(body))

	unauthStatus, _ := postPlaybackJson(t, client, historyUrl, "", map[string]any{limitField: 10})
	require.NotEqual(t, http.StatusOK, unauthStatus)

	var fullPage historyE2eResponse
	require.Eventually(t, func() bool {
		st, raw := postPlaybackJson(t, client, historyUrl, tokenA, map[string]any{limitField: 10})
		if st != http.StatusOK {
			return false
		}
		fullPage = historyE2eResponse{}
		unmarshalErr := json.Unmarshal(raw, &fullPage)
		if unmarshalErr != nil {
			return false
		}
		if len(fullPage.Items) != 2 {
			return false
		}
		return rawInt64(fullPage.Items[0].ListenedMs) == 12000 && rawInt64(fullPage.Items[1].ListenedMs) == 45000
	}, 20*time.Second, 300*time.Millisecond, "expected user A collapsed history rows in ClickHouse")

	require.Len(t, fullPage.Items, 2)
	require.Empty(t, fullPage.NextPageToken)
	require.Equal(t, sessionA2, fullPage.Items[0].SessionId)
	require.Equal(t, reporterA, fullPage.Items[0].ReporterId)
	require.EqualValues(t, 101, rawInt64(fullPage.Items[0].SongId))
	require.Equal(t, "PLAYBACK_CLIENT_TYPE_DESKTOP", enumName(fullPage.Items[0].ClientType, "PLAYBACK_CLIENT_TYPE_", map[int]string{1: "ANDROID", 2: "WEB", 3: "DESKTOP"}))
	require.Equal(t, "PLAYBACK_END_REASON_TRACK_CHANGED", enumName(fullPage.Items[0].EndReason, "PLAYBACK_END_REASON_", map[int]string{
		1: "COMPLETED", 2: "TRACK_CHANGED", 3: "PAUSED", 4: "APP_CLOSED", 5: "ERROR", 6: "LOGOUT", 7: "SESSION_EXPIRED",
	}))
	require.Equal(t, sessionA1, fullPage.Items[1].SessionId)
	require.EqualValues(t, 45000, rawInt64(fullPage.Items[1].ListenedMs), "latest revision listened_ms must win via FINAL")
	require.Equal(t, "PLAYBACK_END_REASON_COMPLETED", enumName(fullPage.Items[1].EndReason, "PLAYBACK_END_REASON_", map[int]string{
		1: "COMPLETED", 2: "TRACK_CHANGED", 3: "PAUSED", 4: "APP_CLOSED", 5: "ERROR", 6: "LOGOUT", 7: "SESSION_EXPIRED",
	}))

	// Pagination with limit=1 and page_token must return the second item without duplicates.
	stFirst, firstBody := postPlaybackJson(t, client, historyUrl, tokenA, map[string]any{limitField: 1})
	require.Equal(t, http.StatusOK, stFirst, string(firstBody))
	var firstPage historyE2eResponse
	require.NoError(t, json.Unmarshal(firstBody, &firstPage))
	require.Len(t, firstPage.Items, 1)
	require.Equal(t, sessionA2, firstPage.Items[0].SessionId)
	require.NotEmpty(t, firstPage.NextPageToken)

	stSecond, secondBody := postPlaybackJson(t, client, historyUrl, tokenA, map[string]any{limitField: 1, "pageToken": firstPage.NextPageToken})
	require.Equal(t, http.StatusOK, stSecond, string(secondBody))
	var secondPage historyE2eResponse
	require.NoError(t, json.Unmarshal(secondBody, &secondPage))
	require.Len(t, secondPage.Items, 1)
	require.Equal(t, sessionA1, secondPage.Items[0].SessionId)
	require.Empty(t, secondPage.NextPageToken)

	// User B only sees own session, never user A's.
	stB, bBody := postPlaybackJson(t, client, historyUrl, tokenB, map[string]any{limitField: 10})
	require.Equal(t, http.StatusOK, stB, string(bBody))
	var bPage historyE2eResponse
	require.NoError(t, json.Unmarshal(bBody, &bPage))
	require.Len(t, bPage.Items, 1)
	require.Equal(t, sessionB1, bPage.Items[0].SessionId)

	// Malformed, tampered, and SQL-injection page tokens return HTTP 400.
	badTokens := []string{
		"%%%not-base64%%%",
		makeHistoryToken(-10, uuid.NewString()),
		makeHistoryToken(0, uuid.NewString()),
		makeHistoryToken(1700000000000, "not-a-uuid"),
		makeHistoryToken(1700000000000, "'); DROP TABLE playback_events; --"),
		"1' OR '1'='1",
	}
	for _, token := range badTokens {
		st, raw := postPlaybackJson(t, client, historyUrl, tokenA, map[string]any{limitField: 10, "pageToken": token})
		require.Equal(t, http.StatusBadRequest, st, "token %q returned %d body %s", token, st, string(raw))
	}

	// Server remains healthy after rejected tokens.
	stAfter, _ := postPlaybackJson(t, client, historyUrl, tokenA, map[string]any{limitField: 10})
	require.Equal(t, http.StatusOK, stAfter)
}

func newHistoryEvent(reporterId, sessionId string, revision int, eventType, endReason, listenedMs, clientType string, occurredAt time.Time) map[string]any {
	event := map[string]any{
		"eventId":               fmt.Sprintf("%s:%s:%d", reporterId, sessionId, revision),
		"reporterId":            reporterId,
		"sessionId":             sessionId,
		"revision":              revision,
		"type":                  eventType,
		"songId":                "101",
		"fileId":                "202",
		"songTitle":             "History Track",
		"artistNames":           "History Artist",
		"artistUuids":           []string{uuid.NewString()},
		"sourceType":            "PLAYBACK_SOURCE_TYPE_ALBUM",
		"sourceId":              "album-history",
		"listenedMs":            listenedMs,
		"positionMs":            "20000",
		"durationMs":            "180000",
		"endReason":             endReason,
		"clientType":            clientType,
		"clientVersion":         "history-e2e",
		"timezoneOffsetMinutes": 0,
		"occurredAt":            occurredAt.Format(time.RFC3339Nano),
		"schemaVersion":         1,
	}
	return event
}

func makeHistoryToken(ms int64, sessionId string) string {
	raw := []byte(fmt.Sprintf(`{"occurred_ms":%d,"session_id":%q}`, ms, sessionId))
	return base64.RawURLEncoding.EncodeToString(raw)
}

func rawInt64(raw json.RawMessage) int64 {
	var strVal string
	unmarshalErr := json.Unmarshal(raw, &strVal)
	if unmarshalErr == nil {
		n, parseErr := json.Number(strVal).Int64()
		if parseErr == nil {
			return n
		}
	}
	var numVal int64
	_ = json.Unmarshal(raw, &numVal)
	return numVal
}

func enumName(raw json.RawMessage, prefix string, numeric map[int]string) string {
	var strVal string
	err := json.Unmarshal(raw, &strVal)
	if err == nil && strVal != "" {
		return strVal
	}
	var numVal float64
	_ = json.Unmarshal(raw, &numVal)
	name, ok := numeric[int(numVal)]
	if !ok {
		return ""
	}
	return prefix + name
}
