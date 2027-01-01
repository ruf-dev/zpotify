package playback_api_impl

import (
	"context"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"google.golang.org/protobuf/types/known/timestamppb"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
)

type fakePlaybackService struct {
	events       []domain.PlaybackEvent
	historyItems []domain.PlaybackHistoryItem
	historyNext  string
	historyErr   error
	historyLimit int32
	historyToken string
}

func (f *fakePlaybackService) ReportEvents(_ context.Context, events []domain.PlaybackEvent) ([]domain.PlaybackEventResult, error) {
	f.events = append(f.events, events...)
	results := make([]domain.PlaybackEventResult, 0, len(events))
	for _, event := range events {
		result := domain.PlaybackEventResult{EventId: event.EventId, Status: domain.PlaybackResultStatusAccepted}
		results = append(results, result)
	}
	return results, nil
}

func Test_ReportEventsMapsContract(t *testing.T) {
	playbackService := &fakePlaybackService{}
	impl := &Impl{stats: playbackService}
	req := newReportEventsRequest()
	response, err := impl.ReportEvents(context.Background(), req)
	require.NoError(t, err)
	require.Len(t, response.GetResults(), 1)
	require.Equal(t, zpotify_api.PlaybackResultStatus_PLAYBACK_RESULT_STATUS_ACCEPTED, response.GetResults()[0].GetStatus())

	require.Len(t, playbackService.events, 1)
	event := playbackService.events[0]
	require.Equal(t, req.GetEvents()[0].GetEventId(), event.EventId)
	require.Equal(t, domain.PlaybackEventTypeStarted, event.Type)
	require.Equal(t, domain.PlaybackSourceTypeFavorites, event.SourceType)
	require.Equal(t, domain.PlaybackClientTypeAndroid, event.ClientType)
	require.Equal(t, domain.PlaybackEndReasonTrackChanged, event.EndReason)
	require.Equal(t, int32(180), event.TimezoneOffsetMinutes)
	require.Len(t, event.ArtistUuids, 1)
	require.Equal(t, uuid.MustParse("33333333-3333-3333-3333-333333333333"), event.ArtistUuids[0])
	require.Equal(t, int64(42), event.SongId)
	require.Equal(t, int64(101), event.FileId)
}

func newReportEventsRequest() *zpotify_api.ReportEvents_Request {
	event := &zpotify_api.PlaybackEvent{
		EventId:               "11111111-1111-1111-1111-111111111111:22222222-2222-2222-2222-222222222222:1",
		ReporterId:            "11111111-1111-1111-1111-111111111111",
		SessionId:             "22222222-2222-2222-2222-222222222222",
		Revision:              1,
		Type:                  zpotify_api.PlaybackEventType_PLAYBACK_EVENT_TYPE_STARTED,
		SongId:                42,
		FileId:                101,
		SongTitle:             "Midnight Signal",
		ArtistNames:           "Neon Echo",
		ArtistUuids:           []string{"33333333-3333-3333-3333-333333333333"},
		SourceType:            zpotify_api.PlaybackSourceType_PLAYBACK_SOURCE_TYPE_FAVORITES,
		SourceId:              "liked",
		ListenedMs:            1000,
		PositionMs:            2000,
		DurationMs:            3000,
		EndReason:             zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_TRACK_CHANGED,
		ClientType:            zpotify_api.PlaybackClientType_PLAYBACK_CLIENT_TYPE_ANDROID,
		ClientVersion:         "0.1.0",
		TimezoneOffsetMinutes: 180,
		OccurredAt:            timestamppb.New(time.Date(2026, 12, 31, 4, 5, 6, 0, time.UTC)),
		SchemaVersion:         1,
	}
	req := &zpotify_api.ReportEvents_Request{Events: []*zpotify_api.PlaybackEvent{event}}
	return req
}
