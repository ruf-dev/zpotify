package playback_api_impl

import (
	"context"
	"testing"
	"time"

	"github.com/stretchr/testify/require"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
)

func (f *fakePlaybackService) GetHistory(
	_ context.Context,
	limit int32,
	pageToken string,
) ([]domain.PlaybackHistoryItem, string, error) {
	f.historyLimit = limit
	f.historyToken = pageToken
	return f.historyItems, f.historyNext, f.historyErr
}

func Test_GetPlaybackHistoryMapsDomainToProto(t *testing.T) {
	occurredAt := time.Date(2026, 12, 31, 20, 15, 10, 500000000, time.UTC)
	svc := &fakePlaybackService{
		historyItems: []domain.PlaybackHistoryItem{
			{
				SessionId:   "s-1",
				ReporterId:  "r-1",
				SongId:      11,
				FileId:      22,
				SongTitle:   "Title",
				ArtistNames: "Artist",
				ClientType:  domain.PlaybackClientTypeDesktop,
				ListenedMs:  33000,
				PositionMs:  12000,
				EndReason:   domain.PlaybackEndReasonTrackChanged,
				OccurredAt:  occurredAt,
			},
		},
		historyNext: "next-token",
	}
	impl := &Impl{stats: svc}
	req := &zpotify_api.GetPlaybackHistory_Request{Limit: 7, PageToken: "in-token"}

	resp, err := impl.GetPlaybackHistory(context.Background(), req)
	require.NoError(t, err)
	require.EqualValues(t, 7, svc.historyLimit)
	require.Equal(t, "in-token", svc.historyToken)
	require.Equal(t, "next-token", resp.GetNextPageToken())
	require.Len(t, resp.GetItems(), 1)
	item := resp.GetItems()[0]
	require.Equal(t, "s-1", item.GetSessionId())
	require.Equal(t, "r-1", item.GetReporterId())
	require.EqualValues(t, 11, item.GetSongId())
	require.EqualValues(t, 22, item.GetFileId())
	require.Equal(t, zpotify_api.PlaybackClientType_PLAYBACK_CLIENT_TYPE_DESKTOP, item.GetClientType())
	require.EqualValues(t, 33000, item.GetListenedMs())
	require.EqualValues(t, 12000, item.GetPositionMs())
	require.Equal(t, zpotify_api.PlaybackEndReason_PLAYBACK_END_REASON_TRACK_CHANGED, item.GetEndReason())
	require.Equal(t, occurredAt.Unix(), item.GetOccurredAt().AsTime().Unix())
}

func Test_GetPlaybackHistoryMapsErrorsToGrpcCodes(t *testing.T) {
	cases := []struct {
		name string
		err  error
		code codes.Code
	}{
		{"bad cursor", service_errors.ErrPlaybackHistoryBadCursor, codes.InvalidArgument},
		{"unauthenticated", service_errors.ErrUnauthenticated, codes.Unauthenticated},
		{"unavailable", service_errors.ErrPlaybackHistoryUnavailable, codes.FailedPrecondition},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			svc := &fakePlaybackService{historyErr: tc.err}
			impl := &Impl{stats: svc}
			req := &zpotify_api.GetPlaybackHistory_Request{}
			_, err := impl.GetPlaybackHistory(context.Background(), req)
			require.Error(t, err)
			st, ok := status.FromError(err)
			require.True(t, ok)
			require.Equal(t, tc.code, st.Code())
		})
	}
}
