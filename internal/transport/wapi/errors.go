package wapi

import (
	"net/http"

	"go.redsock.ru/rerrors"
)

var (
	errNoFileFieldInMultipartForm = rerrors.New("no file field in multipart form")
	errTorrentFileIsEmpty         = rerrors.New("torrent file is empty")
	errTorrentFileIsTooLarge      = rerrors.New("torrent file is too large")
	errInvalidRange               = rerrors.New("invalid range", http.StatusRequestedRangeNotSatisfiable)
)
