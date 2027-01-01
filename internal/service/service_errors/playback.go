package service_errors

import (
	"net/http"

	"go.redsock.ru/rerrors"
	"google.golang.org/grpc/codes"
)

var (
	ErrCrossPlayDisabled      = rerrors.New("cross play disabled", codes.FailedPrecondition, rerrors.WithHttpStatus(http.StatusBadRequest))
	ErrPlaybackInvalid        = rerrors.New("invalid playback request", codes.InvalidArgument, rerrors.WithHttpStatus(http.StatusBadRequest))
	ErrPlaybackQueueTooLarge  = rerrors.New("playback queue too large", codes.InvalidArgument, rerrors.WithHttpStatus(http.StatusBadRequest))
	ErrPlaybackStreamNotFound = rerrors.New("playback stream not found", codes.NotFound, rerrors.WithHttpStatus(http.StatusNotFound))
	ErrPlaybackDeviceMismatch = rerrors.New("playback device mismatch", codes.PermissionDenied, rerrors.WithHttpStatus(http.StatusForbidden))
	ErrPlaybackTargetOffline  = rerrors.New("playback target offline", codes.FailedPrecondition, rerrors.WithHttpStatus(http.StatusBadRequest))

	ErrPlaybackHistoryUnavailable = rerrors.New("playback history is unavailable", codes.FailedPrecondition, rerrors.WithHttpStatus(http.StatusBadRequest))
	ErrPlaybackHistoryBadCursor   = rerrors.New("invalid playback history page token", codes.InvalidArgument, rerrors.WithHttpStatus(http.StatusBadRequest))
)
