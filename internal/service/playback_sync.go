package service

import (
	"context"
	"time"

	"go.zpotify.ru/zpotify/internal/domain"
)

type PlaybackSyncService interface {
	GetCapabilities(ctx context.Context) (bool, error)
	Report(ctx context.Context, report domain.PlaybackReport) (domain.PlaybackStream, bool, error)
	List(ctx context.Context) ([]domain.PlaybackStream, time.Time, error)
	Watch(ctx context.Context, deviceId string) (<-chan domain.PlaybackWatchEvent, error)
	SendCommand(ctx context.Context, command domain.PlaybackCommand) (domain.PlaybackCommand, bool, error)
	CloseStream(ctx context.Context, streamId, deviceId string) error
}
