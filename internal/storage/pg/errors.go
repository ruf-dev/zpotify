package pg

import "go.redsock.ru/rerrors"

var ErrUnsupportedArtistSongRole = rerrors.New("unsupported artist song role")

var (
	errNotImplemented = rerrors.New("not implemented")
)
