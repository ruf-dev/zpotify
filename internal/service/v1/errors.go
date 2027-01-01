package v1

import (
	"go.redsock.ru/rerrors"
	"google.golang.org/grpc/codes"
)

var (
	errTorrentFilePathEscapesTheDownloadDir      = rerrors.New("torrent file path escapes the download dir")
	errTorrentDownloadDirIsNotConfigured         = rerrors.New("torrent download dir is not configured")
	errTorrentHasNoName                          = rerrors.New("torrent has no name")
	errTorrentNameEscapesTheDownloadDir          = rerrors.New("torrent name escapes the download dir")
	errTorrentNameResolvesToTheDownloadDirItself = rerrors.New("torrent name resolves to the download dir itself")
)

var (
	errArtistNotFound                          = rerrors.New("artist not found")
	errUnexpectedTelegramUploadGroupResultType = rerrors.New("unexpected telegram upload group result type")
)

var (
	errPlaybackL2EmptyPayload = rerrors.New("empty cross-play l2 payload")
	errPlaybackL2UnknownOp    = rerrors.New("unknown cross-play l2 op kind")
)

var errNoUserIdInContext = rerrors.New("no user id in context", codes.Unauthenticated)
