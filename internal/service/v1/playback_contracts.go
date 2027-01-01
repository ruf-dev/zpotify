package v1

import (
	"context"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
)

var ErrPlaybackQueueFull = rerrors.New("playback event writer queue is full")

type PlaybackEventSink interface {
	Write(ctx context.Context, events []domain.PlaybackEvent) error
}

type PlaybackEventWriter interface {
	Enqueue(ctx context.Context, events []domain.PlaybackEvent) error
}

type PlaybackHistoryCursor struct {
	OccurredMs int64
	SessionId  string
}

type PlaybackHistoryReader interface {
	ListPlaybackHistory(ctx context.Context, userId int64, limit int, cursor *PlaybackHistoryCursor) ([]domain.PlaybackHistoryItem, error)
}
