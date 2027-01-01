package v1

import (
	"context"
	"encoding/base64"
	"encoding/json"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

const (
	defaultPlaybackHistoryLimit = 50
	maxPlaybackHistoryLimit     = 200
)

type playbackHistoryPageToken struct {
	OccurredMs int64  `json:"occurred_ms"`
	SessionId  string `json:"session_id"`
}

type unavailablePlaybackHistoryReader struct{}

func (unavailablePlaybackHistoryReader) ListPlaybackHistory(
	context.Context,
	int64,
	int,
	*PlaybackHistoryCursor,
) ([]domain.PlaybackHistoryItem, error) {
	return nil, rerrors.Wrap(service_errors.ErrPlaybackHistoryUnavailable)
}

func (s *PlaybackService) GetHistory(
	ctx context.Context,
	limit int32,
	pageToken string,
) ([]domain.PlaybackHistoryItem, string, error) {
	user, ok := user_context.GetUserContext(ctx)
	if !ok {
		return nil, "", rerrors.Wrap(service_errors.ErrUnauthenticated, "error getting playback history")
	}

	pageSize := normalizePlaybackHistoryLimit(limit)
	cursor, err := parsePlaybackHistoryCursor(pageToken)
	if err != nil {
		return nil, "", rerrors.Wrap(err, "error parsing playback history cursor")
	}

	fetched, err := s.historyReader.ListPlaybackHistory(ctx, user.UserId, pageSize, cursor)
	if err != nil {
		return nil, "", rerrors.Wrap(err, "error listing playback history")
	}
	if len(fetched) <= pageSize {
		return fetched, "", nil
	}

	page := fetched[:pageSize]
	last := page[len(page)-1]
	nextCursor := playbackHistoryPageToken{
		OccurredMs: last.OccurredAt.UnixMilli(),
		SessionId:  last.SessionId,
	}
	nextToken, err := encodePlaybackHistoryCursor(nextCursor)
	if err != nil {
		return nil, "", rerrors.Wrap(err, "error encoding playback history cursor")
	}
	return page, nextToken, nil
}

func normalizePlaybackHistoryLimit(limit int32) int {
	if limit <= 0 {
		return defaultPlaybackHistoryLimit
	}
	if limit > maxPlaybackHistoryLimit {
		return maxPlaybackHistoryLimit
	}
	return int(limit)
}

func parsePlaybackHistoryCursor(raw string) (*PlaybackHistoryCursor, error) {
	if raw == "" {
		return nil, nil
	}
	decoded, err := base64.RawURLEncoding.DecodeString(raw)
	if err != nil {
		return nil, rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor, "error decoding page token")
	}
	var token playbackHistoryPageToken
	err = json.Unmarshal(decoded, &token)
	if err != nil {
		return nil, rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor, "error parsing page token json")
	}
	if token.OccurredMs <= 0 {
		return nil, rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor)
	}
	parsedUuid, err := uuid.Parse(token.SessionId)
	if err != nil || parsedUuid == uuid.Nil {
		return nil, rerrors.Wrap(service_errors.ErrPlaybackHistoryBadCursor)
	}
	cursor := &PlaybackHistoryCursor{OccurredMs: token.OccurredMs, SessionId: parsedUuid.String()}
	return cursor, nil
}

func encodePlaybackHistoryCursor(token playbackHistoryPageToken) (string, error) {
	raw, err := json.Marshal(token)
	if err != nil {
		return "", rerrors.Wrap(err, "error marshaling page token")
	}
	return base64.RawURLEncoding.EncodeToString(raw), nil
}
