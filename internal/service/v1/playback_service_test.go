package v1_test

import (
	"context"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/background/playback_writer"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
)

type fakePlaybackWriter struct {
	events []domain.PlaybackEvent
	err    error
}

func (f *fakePlaybackWriter) Enqueue(_ context.Context, events []domain.PlaybackEvent) error {
	f.events = append(f.events, events...)
	return f.err
}

func Test_ReportEventsAccepted(t *testing.T) {
	writer := &fakePlaybackWriter{}
	playbackService := v1.NewPlaybackService(writer, nil)
	ctx := playbackUserContext()
	events := []domain.PlaybackEvent{newValidPlaybackEvent()}
	results, err := playbackService.ReportEvents(ctx, events)
	require.NoError(t, err)
	expected := []domain.PlaybackEventResult{{EventId: events[0].EventId, Status: domain.PlaybackResultStatusAccepted}}
	require.Equal(t, expected, results)
	require.Len(t, writer.events, 1)
	require.Equal(t, int64(42), writer.events[0].UserId)
	require.False(t, writer.events[0].ReceivedAt.IsZero())
}

func Test_ReportEventsQueueFull(t *testing.T) {
	writer := &fakePlaybackWriter{err: rerrors.Wrap(v1.ErrPlaybackQueueFull, "writer wrapped queue full")}
	playbackService := v1.NewPlaybackService(writer, nil)
	events := []domain.PlaybackEvent{newValidPlaybackEvent()}
	results, err := playbackService.ReportEvents(playbackUserContext(), events)
	require.NoError(t, err)
	expected := []domain.PlaybackEventResult{{EventId: events[0].EventId, Status: domain.PlaybackResultStatusRetryLater}}
	require.Equal(t, expected, results)
}

func Test_ReportEventsRealWriterQueueFull(t *testing.T) {
	discardSink := playbackDiscardSink{}
	task := playback_writer.New(discardSink, 1)
	defer task.Stop()

	playbackService := v1.NewPlaybackService(task, nil)
	ctx := playbackUserContext()

	first := newValidPlaybackEvent()
	firstResults, err := playbackService.ReportEvents(ctx, []domain.PlaybackEvent{first})
	require.NoError(t, err)
	require.Equal(t, domain.PlaybackResultStatusAccepted, firstResults[0].Status)

	second := newValidPlaybackEvent()
	secondResults, err := playbackService.ReportEvents(ctx, []domain.PlaybackEvent{second})
	require.NoError(t, err)
	require.Equal(t, domain.PlaybackResultStatusRetryLater, secondResults[0].Status)
}

type playbackDiscardSink struct{}

func (playbackDiscardSink) Write(context.Context, []domain.PlaybackEvent) error {
	return nil
}

func Test_ReportEventsRejectsInvalid(t *testing.T) {
	cases := []struct {
		name   string
		mutate func(*domain.PlaybackEvent)
	}{
		{"identity", func(event *domain.PlaybackEvent) { event.EventId = "invalid" }},
		{"revision", func(event *domain.PlaybackEvent) { event.Revision = 0 }},
		{"event type", func(event *domain.PlaybackEvent) { event.Type = domain.PlaybackEventTypeUnspecified }},
		{"client type", func(event *domain.PlaybackEvent) { event.ClientType = domain.PlaybackClientTypeUnspecified }},
		{"finished reason", func(event *domain.PlaybackEvent) {
			event.Type = domain.PlaybackEventTypeFinished
			event.EndReason = domain.PlaybackEndReasonUnspecified
		}},
		{"title", func(event *domain.PlaybackEvent) { event.SongTitle = strings.Repeat("x", 257) }},
		{"artist uuid", func(event *domain.PlaybackEvent) { event.ArtistUuids = []uuid.UUID{uuid.Nil} }},
		{"timezone", func(event *domain.PlaybackEvent) { event.TimezoneOffsetMinutes = 841 }},
		{"counter", func(event *domain.PlaybackEvent) { event.ListenedMs = 31*24*60*60*1000 + 1 }},
		{"future", func(event *domain.PlaybackEvent) { event.OccurredAt = time.Now().Add(25 * time.Hour) }},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			writer := &fakePlaybackWriter{}
			playbackService := v1.NewPlaybackService(writer, nil)
			event := newValidPlaybackEvent()
			tc.mutate(&event)
			events := []domain.PlaybackEvent{event}
			results, err := playbackService.ReportEvents(playbackUserContext(), events)
			require.NoError(t, err)
			expected := []domain.PlaybackEventResult{{EventId: event.EventId, Status: domain.PlaybackResultStatusRejected}}
			require.Equal(t, expected, results)
			require.Empty(t, writer.events)
		})
	}
}

func Test_ReportEventsRejectsOversizedBatch(t *testing.T) {
	writer := &fakePlaybackWriter{}
	playbackService := v1.NewPlaybackService(writer, nil)
	events := make([]domain.PlaybackEvent, 101)
	for index := range events {
		events[index] = newValidPlaybackEvent()
	}
	results, err := playbackService.ReportEvents(playbackUserContext(), events)
	require.NoError(t, err)
	require.Len(t, results, 101)
	for _, result := range results {
		require.Equal(t, domain.PlaybackResultStatusRejected, result.Status)
	}
	require.Empty(t, writer.events)
}

func Test_ReportEventsRequiresAuthentication(t *testing.T) {
	writer := &fakePlaybackWriter{}
	playbackService := v1.NewPlaybackService(writer, nil)
	events := []domain.PlaybackEvent{newValidPlaybackEvent()}
	_, err := playbackService.ReportEvents(context.Background(), events)
	require.ErrorIs(t, err, service_errors.ErrUnauthenticated)
}

func playbackUserContext() context.Context {
	user := user_context.UserContext{UserId: 42}
	ctx := user_context.WithUserContext(context.Background(), user)
	return ctx
}

func newValidPlaybackEvent() domain.PlaybackEvent {
	reporterUuid := uuid.MustParse("11111111-1111-1111-1111-111111111111")
	sessionUuid := uuid.MustParse("22222222-2222-2222-2222-222222222222")
	artistUuid := uuid.MustParse("33333333-3333-3333-3333-333333333333")
	event := domain.PlaybackEvent{
		EventId:               reporterUuid.String() + ":" + sessionUuid.String() + ":1",
		ReporterUuid:          reporterUuid,
		SessionUuid:           sessionUuid,
		Revision:              1,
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
		OccurredAt:            time.Now().Add(-time.Minute),
		SchemaVersion:         1,
	}
	return event
}
