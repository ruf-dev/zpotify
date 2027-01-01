package playback_api_impl

import (
	"context"
	"time"

	"github.com/google/uuid"
	"go.redsock.ru/rerrors"
	"google.golang.org/protobuf/types/known/timestamppb"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
)

func (impl *Impl) ReportEvents(ctx context.Context, req *zpotify_api.ReportEvents_Request) (*zpotify_api.ReportEvents_Response, error) {
	events := make([]domain.PlaybackEvent, 0, len(req.GetEvents()))
	for _, event := range req.GetEvents() {
		mapped := toPlaybackEvent(event)
		events = append(events, mapped)
	}

	results, err := impl.stats.ReportEvents(ctx, events)
	if err != nil {
		return nil, rerrors.Wrap(err, "error reporting playback events")
	}

	response := &zpotify_api.ReportEvents_Response{Results: make([]*zpotify_api.PlaybackEventResult, 0, len(results))}
	for _, result := range results {
		mapped := &zpotify_api.PlaybackEventResult{
			EventId: result.EventId,
			Status:  toProtoResultStatus(result.Status),
		}
		response.Results = append(response.Results, mapped)
	}
	return response, nil
}

func toPlaybackEvent(event *zpotify_api.PlaybackEvent) domain.PlaybackEvent {
	artistUuids := make([]uuid.UUID, 0, len(event.GetArtistUuids()))
	for _, value := range event.GetArtistUuids() {
		artistUuid := parsePlaybackUuid(value)
		artistUuids = append(artistUuids, artistUuid)
	}

	mapped := domain.PlaybackEvent{
		EventId:               event.GetEventId(),
		ReporterUuid:          parsePlaybackUuid(event.GetReporterId()),
		SessionUuid:           parsePlaybackUuid(event.GetSessionId()),
		Revision:              event.GetRevision(),
		Type:                  toPlaybackEventType(event.GetType()),
		SongId:                event.GetSongId(),
		FileId:                event.GetFileId(),
		SongTitle:             event.GetSongTitle(),
		ArtistNames:           event.GetArtistNames(),
		ArtistUuids:           artistUuids,
		SourceType:            toPlaybackSourceType(event.GetSourceType()),
		SourceId:              event.GetSourceId(),
		ListenedMs:            event.GetListenedMs(),
		PositionMs:            event.GetPositionMs(),
		DurationMs:            event.GetDurationMs(),
		EndReason:             toPlaybackEndReason(event.GetEndReason()),
		ClientType:            toPlaybackClientType(event.GetClientType()),
		ClientVersion:         event.GetClientVersion(),
		TimezoneOffsetMinutes: event.GetTimezoneOffsetMinutes(),
		OccurredAt:            toPlaybackTime(event.GetOccurredAt()),
		SchemaVersion:         event.GetSchemaVersion(),
	}
	return mapped
}

func parsePlaybackUuid(value string) uuid.UUID {
	parsed, err := uuid.Parse(value)
	if err != nil {
		return uuid.Nil
	}
	return parsed
}

func toPlaybackTime(value *timestamppb.Timestamp) time.Time {
	if value == nil {
		return time.Time{}
	}
	return value.AsTime()
}

func toPlaybackEventType(value zpotify_api.PlaybackEventType) domain.PlaybackEventType {
	switch value {
	case zpotify_api.PlaybackEventType_PLAYBACK_EVENT_TYPE_STARTED:
		return domain.PlaybackEventTypeStarted
	case zpotify_api.PlaybackEventType_PLAYBACK_EVENT_TYPE_PROGRESS:
		return domain.PlaybackEventTypeProgress
	case zpotify_api.PlaybackEventType_PLAYBACK_EVENT_TYPE_FINISHED:
		return domain.PlaybackEventTypeFinished
	default:
		return domain.PlaybackEventTypeUnspecified
	}
}

func toPlaybackEndReason(value zpotify_api.PlaybackEndReason) domain.PlaybackEndReason {
	switch value {
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_COMPLETED:
		return domain.PlaybackEndReasonCompleted
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_TRACK_CHANGED:
		return domain.PlaybackEndReasonTrackChanged
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_PAUSED:
		return domain.PlaybackEndReasonPaused
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_APP_CLOSED:
		return domain.PlaybackEndReasonAppClosed
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_ERROR:
		return domain.PlaybackEndReasonError
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_LOGOUT:
		return domain.PlaybackEndReasonLogout
	case zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_SESSION_EXPIRED:
		return domain.PlaybackEndReasonSessionExpired
	default:
		return domain.PlaybackEndReasonUnspecified
	}
}

func toPlaybackClientType(value zpotify_api.PlaybackClientType) domain.PlaybackClientType {
	switch value {
	case zpotify_api.PlaybackClientType_PLAYBACK_CLIENT_TYPE_ANDROID:
		return domain.PlaybackClientTypeAndroid
	case zpotify_api.PlaybackClientType_PLAYBACK_CLIENT_TYPE_WEB:
		return domain.PlaybackClientTypeWeb
	case zpotify_api.PlaybackClientType_PLAYBACK_CLIENT_TYPE_DESKTOP:
		return domain.PlaybackClientTypeDesktop
	default:
		return domain.PlaybackClientTypeUnspecified
	}
}

func toPlaybackSourceType(value zpotify_api.PlaybackSourceType) domain.PlaybackSourceType {
	switch value {
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_FAVORITES:
		return domain.PlaybackSourceTypeFavorites
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_PLAYLIST:
		return domain.PlaybackSourceTypePlaylist
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_ALBUM:
		return domain.PlaybackSourceTypeAlbum
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_ARTIST:
		return domain.PlaybackSourceTypeArtist
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_SEARCH:
		return domain.PlaybackSourceTypeSearch
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_FEED:
		return domain.PlaybackSourceTypeFeed
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_DOWNLOADS:
		return domain.PlaybackSourceTypeDownloads
	case zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_EXTERNAL:
		return domain.PlaybackSourceTypeExternal
	default:
		return domain.PlaybackSourceTypeUnspecified
	}
}

func toProtoResultStatus(value domain.PlaybackResultStatus) zpotify_api.PlaybackResultStatus {
	switch value {
	case domain.PlaybackResultStatusAccepted:
		return zpotify_api.PlaybackResultStatus_PLAYBACK_RESULT_STATUS_ACCEPTED
	case domain.PlaybackResultStatusRetryLater:
		return zpotify_api.PlaybackResultStatus_PLAYBACK_RESULT_STATUS_RETRY_LATER
	case domain.PlaybackResultStatusRejected:
		return zpotify_api.PlaybackResultStatus_PLAYBACK_RESULT_STATUS_REJECTED
	default:
		return zpotify_api.PlaybackResultStatus_PLAYBACK_RESULT_STATUS_UNSPECIFIED
	}
}
