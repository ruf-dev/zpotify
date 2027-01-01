package clickhouse

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
	"go.zpotify.ru/zpotify/internal/utils"
)

const historyColumns = "session_id, reporter_id, song_id, file_id, song_title, artist_names, " +
	"end_reason, client_type, listened_ms, position_ms, toUnixTimestamp64Milli(occurred_at) AS occurred_ms"

type playbackHistoryRow struct {
	SessionId   string      `json:"session_id"`
	ReporterId  string      `json:"reporter_id"`
	SongId      json.Number `json:"song_id"`
	FileId      json.Number `json:"file_id"`
	SongTitle   string      `json:"song_title"`
	ArtistNames string      `json:"artist_names"`
	EndReason   string      `json:"end_reason"`
	ClientType  string      `json:"client_type"`
	ListenedMs  json.Number `json:"listened_ms"`
	PositionMs  json.Number `json:"position_ms"`
	OccurredMs  json.Number `json:"occurred_ms"`
}

func (s *Sink) ListPlaybackHistory(
	ctx context.Context,
	userId int64,
	limit int,
	cursor *v1.PlaybackHistoryCursor,
) ([]domain.PlaybackHistoryItem, error) {
	if limit <= 0 {
		limit = 1
	}
	query, err := buildHistoryQuery(s.database, s.table, userId, limit, cursor)
	if err != nil {
		return nil, rerrors.Wrap(err, "error building clickhouse history query")
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, s.endpoint.String(), strings.NewReader(query))
	if err != nil {
		return nil, rerrors.Wrap(err, "error creating clickhouse history request")
	}
	req.Header.Set("Content-Type", "text/plain; charset=utf-8")
	if s.user != "" {
		req.SetBasicAuth(s.user, s.password)
	}

	response, err := s.client.Do(req) //nolint:bodyclose // closed via utils.CloseWithLog
	if err != nil {
		return nil, rerrors.Wrap(err, "error querying clickhouse history")
	}
	defer utils.CloseWithLog(response.Body, "clickhouse history response body")

	if response.StatusCode < http.StatusOK || response.StatusCode >= http.StatusMultipleChoices {
		_, _ = io.Copy(io.Discard, response.Body)
		return nil, rerrors.Wrap(ErrUnexpectedStatus, fmt.Sprintf("unexpected status: %d", response.StatusCode))
	}

	items := make([]domain.PlaybackHistoryItem, 0, limit)
	decoder := json.NewDecoder(response.Body)
	for {
		var row playbackHistoryRow
		decodeErr := decoder.Decode(&row)
		if errors.Is(decodeErr, io.EOF) {
			break
		}
		if decodeErr != nil {
			return nil, rerrors.Wrap(decodeErr, "error decoding clickhouse history row")
		}
		item, convErr := row.toDomain()
		if convErr != nil {
			return nil, rerrors.Wrap(convErr, "error converting clickhouse history row")
		}
		items = append(items, item)
	}
	return items, nil
}

func buildHistoryQuery(
	database string,
	table string,
	userId int64,
	limit int,
	cursor *v1.PlaybackHistoryCursor,
) (string, error) {
	var cursorUuid uuid.UUID
	if cursor != nil {
		if cursor.OccurredMs <= 0 {
			return "", rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor)
		}
		parsedUuid, parseErr := uuid.Parse(cursor.SessionId)
		if parseErr != nil || parsedUuid == uuid.Nil {
			return "", rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor)
		}
		cursorUuid = parsedUuid
	}

	fetchLimit := limit + 1
	var builder strings.Builder
	builder.WriteString("SELECT ")
	builder.WriteString(historyColumns)
	builder.WriteString(" FROM ")
	builder.WriteString(database)
	builder.WriteByte('.')
	builder.WriteString(table)
	builder.WriteString(" FINAL WHERE user_id = ")
	builder.WriteString(strconv.FormatInt(userId, 10))
	if cursor != nil {
		builder.WriteString(" AND (toUnixTimestamp64Milli(occurred_at), session_id) < (")
		builder.WriteString(strconv.FormatInt(cursor.OccurredMs, 10))
		builder.WriteString(", toUUID('")
		builder.WriteString(cursorUuid.String())
		builder.WriteString("'))")
	}
	builder.WriteString(" ORDER BY occurred_at DESC, session_id DESC LIMIT ")
	builder.WriteString(strconv.Itoa(fetchLimit))
	builder.WriteString(" FORMAT JSONEachRow")
	return builder.String(), nil
}

func (r playbackHistoryRow) toDomain() (domain.PlaybackHistoryItem, error) {
	songId, err := r.SongId.Int64()
	if err != nil {
		return domain.PlaybackHistoryItem{}, rerrors.Wrap(err, "error parsing song id")
	}
	fileId, err := r.FileId.Int64()
	if err != nil {
		return domain.PlaybackHistoryItem{}, rerrors.Wrap(err, "error parsing file id")
	}
	listenedMs, err := strconv.ParseUint(r.ListenedMs.String(), 10, 64)
	if err != nil {
		return domain.PlaybackHistoryItem{}, rerrors.Wrap(err, "error parsing listened ms")
	}
	positionMs, err := strconv.ParseUint(r.PositionMs.String(), 10, 64)
	if err != nil {
		return domain.PlaybackHistoryItem{}, rerrors.Wrap(err, "error parsing position ms")
	}
	occurredMs, err := r.OccurredMs.Int64()
	if err != nil {
		return domain.PlaybackHistoryItem{}, rerrors.Wrap(err, "error parsing occurred ms")
	}

	item := domain.PlaybackHistoryItem{
		SessionId:   r.SessionId,
		ReporterId:  r.ReporterId,
		SongId:      songId,
		FileId:      fileId,
		SongTitle:   r.SongTitle,
		ArtistNames: r.ArtistNames,
		ClientType:  parseHistoryClientType(r.ClientType),
		ListenedMs:  listenedMs,
		PositionMs:  positionMs,
		EndReason:   parseHistoryEndReason(r.EndReason),
		OccurredAt:  time.UnixMilli(occurredMs).UTC(),
	}
	return item, nil
}

func parseHistoryClientType(value string) domain.PlaybackClientType {
	switch value {
	case "android", "1":
		return domain.PlaybackClientTypeAndroid
	case "web", "2":
		return domain.PlaybackClientTypeWeb
	case "desktop", "3":
		return domain.PlaybackClientTypeDesktop
	default:
		return domain.PlaybackClientTypeUnspecified
	}
}

func parseHistoryEndReason(value string) domain.PlaybackEndReason {
	switch value {
	case "completed":
		return domain.PlaybackEndReasonCompleted
	case "track_changed":
		return domain.PlaybackEndReasonTrackChanged
	case "paused":
		return domain.PlaybackEndReasonPaused
	case "app_closed":
		return domain.PlaybackEndReasonAppClosed
	case "error":
		return domain.PlaybackEndReasonError
	case "logout":
		return domain.PlaybackEndReasonLogout
	case "session_expired":
		return domain.PlaybackEndReasonSessionExpired
	default:
		return domain.PlaybackEndReasonUnspecified
	}
}
