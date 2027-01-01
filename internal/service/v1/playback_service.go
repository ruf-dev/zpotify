package v1

import (
	"context"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

const (
	maxPlaybackBatchEvents    = 100
	maxPlaybackEventIdLength  = 128
	maxPlaybackTitleLength    = 256
	maxPlaybackArtistsLength  = 2048
	maxPlaybackArtistCount    = 20
	maxPlaybackSourceIdLength = 128
	maxPlaybackVersionLength  = 32
	maxPlaybackCounterMs      = uint64(31 * 24 * 60 * 60 * 1000)
	maxPlaybackTimezoneOffset = 14 * 60
)

type PlaybackService struct {
	writer        PlaybackEventWriter
	historyReader PlaybackHistoryReader
}

func NewPlaybackService(writer PlaybackEventWriter, historyReader PlaybackHistoryReader) *PlaybackService {
	if historyReader == nil {
		historyReader = unavailablePlaybackHistoryReader{}
	}
	service := &PlaybackService{writer: writer, historyReader: historyReader}
	return service
}

func (s *PlaybackService) ReportEvents(ctx context.Context, events []domain.PlaybackEvent) ([]domain.PlaybackEventResult, error) {
	user, ok := user_context.GetUserContext(ctx)
	if !ok {
		return nil, rerrors.Wrap(service_errors.ErrUnauthenticated, "error reporting playback events")
	}

	now := time.Now().UTC()
	results := make([]domain.PlaybackEventResult, 0, len(events))
	if len(events) > maxPlaybackBatchEvents {
		for _, event := range events {
			result := domain.PlaybackEventResult{EventId: event.EventId, Status: domain.PlaybackResultStatusRejected}
			results = append(results, result)
		}
		return results, nil
	}

	validEvents := make([]domain.PlaybackEvent, 0, len(events))
	validIndexes := make([]int, 0, len(events))
	for index, event := range events {
		result := domain.PlaybackEventResult{EventId: event.EventId, Status: domain.PlaybackResultStatusRejected}
		results = append(results, result)
		if !validPlaybackEvent(event, now) {
			continue
		}

		event.UserId = user.UserId
		event.ReceivedAt = now
		validEvents = append(validEvents, event)
		validIndexes = append(validIndexes, index)
	}

	if len(validEvents) == 0 {
		return results, nil
	}

	err := s.writer.Enqueue(ctx, validEvents)
	if err == nil {
		for _, index := range validIndexes {
			results[index].Status = domain.PlaybackResultStatusAccepted
		}
		return results, nil
	}
	if errors.Is(err, ErrPlaybackQueueFull) {
		for _, index := range validIndexes {
			results[index].Status = domain.PlaybackResultStatusRetryLater
		}
		return results, nil
	}
	return nil, rerrors.Wrap(err, "error enqueueing playback events")
}

func validPlaybackEvent(event domain.PlaybackEvent, now time.Time) bool {
	if event.ReporterUuid == uuid.Nil || event.SessionUuid == uuid.Nil || event.Revision == 0 {
		return false
	}
	expectedId := fmt.Sprintf("%s:%s:%d", event.ReporterUuid, event.SessionUuid, event.Revision)
	if event.EventId != expectedId || len(event.EventId) > maxPlaybackEventIdLength {
		return false
	}
	if event.Type == domain.PlaybackEventTypeUnspecified || event.ClientType == domain.PlaybackClientTypeUnspecified {
		return false
	}
	if event.SourceType == domain.PlaybackSourceTypeUnspecified || event.SongId <= 0 || event.FileId <= 0 {
		return false
	}
	if event.Type == domain.PlaybackEventTypeFinished && event.EndReason == domain.PlaybackEndReasonUnspecified {
		return false
	}
	if len(event.SongTitle) > maxPlaybackTitleLength || len(event.ArtistNames) > maxPlaybackArtistsLength {
		return false
	}
	if len(event.ArtistUuids) > maxPlaybackArtistCount || len(event.SourceId) > maxPlaybackSourceIdLength {
		return false
	}
	for _, artistUuid := range event.ArtistUuids {
		if artistUuid == uuid.Nil {
			return false
		}
	}
	if len(event.ClientVersion) > maxPlaybackVersionLength || event.TimezoneOffsetMinutes > maxPlaybackTimezoneOffset ||
		event.TimezoneOffsetMinutes < -maxPlaybackTimezoneOffset {
		return false
	}
	if event.ListenedMs > maxPlaybackCounterMs || event.PositionMs > maxPlaybackCounterMs ||
		event.DurationMs > maxPlaybackCounterMs {
		return false
	}
	if event.OccurredAt.IsZero() || event.OccurredAt.After(now.Add(24*time.Hour)) {
		return false
	}
	return true
}
