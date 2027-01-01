package v1_test

import (
	"context"
	"encoding/base64"
	"fmt"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
)

type fakeHistoryReader struct {
	items  []domain.PlaybackHistoryItem
	err    error
	calls  int
	userId int64
	limit  int
	cursor *v1.PlaybackHistoryCursor
}

func (f *fakeHistoryReader) ListPlaybackHistory(
	_ context.Context,
	userId int64,
	limit int,
	cursor *v1.PlaybackHistoryCursor,
) ([]domain.PlaybackHistoryItem, error) {
	f.calls++
	f.userId = userId
	f.limit = limit
	f.cursor = cursor
	return f.items, f.err
}

func Test_GetHistoryLimitClamping(t *testing.T) {
	cases := []struct {
		name  string
		limit int32
		want  int
	}{
		{"zero default", 0, 50},
		{"negative default", -3, 50},
		{"explicit", 25, 25},
		{"over cap", 500, 200},
		{"way over cap", 100000, 200},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			reader := &fakeHistoryReader{}
			svc := v1.NewPlaybackService(&fakePlaybackWriter{}, reader)
			_, next, err := svc.GetHistory(historyUserCtx(77), tc.limit, "")
			require.NoError(t, err)
			require.Empty(t, next)
			require.Equal(t, 1, reader.calls)
			require.EqualValues(t, 77, reader.userId)
			require.Equal(t, tc.want, reader.limit)
			require.Nil(t, reader.cursor)
		})
	}
}

func Test_GetHistoryPaginationToken(t *testing.T) {
	baseTime := time.Date(2027, 1, 1, 12, 0, 0, 0, time.UTC)
	firstId := uuid.NewString()
	secondId := uuid.NewString()
	reader := &fakeHistoryReader{
		items: []domain.PlaybackHistoryItem{
			{SessionId: firstId, OccurredAt: baseTime},
			{SessionId: secondId, OccurredAt: baseTime.Add(-time.Second)},
		},
	}
	svc := v1.NewPlaybackService(&fakePlaybackWriter{}, reader)

	page, nextToken, err := svc.GetHistory(historyUserCtx(5), 1, "")
	require.NoError(t, err)
	require.Len(t, page, 1)
	require.Equal(t, firstId, page[0].SessionId)
	require.NotEmpty(t, nextToken)

	rawToken, err := base64.RawURLEncoding.DecodeString(nextToken)
	require.NoError(t, err)
	require.Contains(t, string(rawToken), `"occurred_ms":`)

	_, _, err = svc.GetHistory(historyUserCtx(5), 1, nextToken)
	require.NoError(t, err)
	require.NotNil(t, reader.cursor)
	require.Equal(t, baseTime.UnixMilli(), reader.cursor.OccurredMs)
	require.Equal(t, firstId, reader.cursor.SessionId)

	reader.items = reader.items[:1]
	_, lastNext, err := svc.GetHistory(historyUserCtx(5), 1, nextToken)
	require.NoError(t, err)
	require.Empty(t, lastNext)
}

func Test_GetHistoryRejectsBadPageTokensBeforeReader(t *testing.T) {
	tokens := map[string]string{
		"not base64":        "%%%not-base64%%%",
		"not json":          base64.RawURLEncoding.EncodeToString([]byte("not json")),
		"negative ms":       historyTokenJSON(t, -100, uuid.NewString()),
		"zero ms":           historyTokenJSON(t, 0, uuid.NewString()),
		"bad uuid":          historyTokenJSON(t, 1700000000000, "abc"),
		"injection session": historyTokenJSON(t, 1700000000000, "'); DROP TABLE x; --"),
		"nil uuid":          historyTokenJSON(t, 1700000000000, uuid.Nil.String()),
	}
	for name, token := range tokens {
		t.Run(name, func(t *testing.T) {
			reader := &fakeHistoryReader{}
			svc := v1.NewPlaybackService(&fakePlaybackWriter{}, reader)
			_, _, err := svc.GetHistory(historyUserCtx(42), 10, token)
			require.ErrorIs(t, err, service_errors.ErrPlaybackHistoryBadCursor)
			require.Equal(t, 0, reader.calls)
		})
	}
}

func Test_GetHistoryAuthAndAvailabilityErrors(t *testing.T) {
	svc := v1.NewPlaybackService(&fakePlaybackWriter{}, nil)
	_, _, err := svc.GetHistory(context.Background(), 10, "")
	require.ErrorIs(t, err, service_errors.ErrUnauthenticated)

	reader := &fakeHistoryReader{err: rerrors.Wrap(service_errors.ErrPlaybackHistoryUnavailable)}
	unavailableSvc := v1.NewPlaybackService(&fakePlaybackWriter{}, reader)
	_, _, err = unavailableSvc.GetHistory(historyUserCtx(42), 10, "")
	require.ErrorIs(t, err, service_errors.ErrPlaybackHistoryUnavailable)

	disabledSvc := v1.NewPlaybackService(&fakePlaybackWriter{}, nil)
	_, _, err = disabledSvc.GetHistory(historyUserCtx(42), 10, "")
	require.ErrorIs(t, err, service_errors.ErrPlaybackHistoryUnavailable)
}

func historyUserCtx(userId int64) context.Context {
	user := user_context.UserContext{UserId: userId}
	return user_context.WithUserContext(context.Background(), user)
}

func historyTokenJSON(t *testing.T, ms int64, sessionId string) string {
	t.Helper()
	raw := []byte(fmt.Sprintf(`{"occurred_ms":%d,"session_id":%q}`, ms, sessionId))
	return base64.RawURLEncoding.EncodeToString(raw)
}
