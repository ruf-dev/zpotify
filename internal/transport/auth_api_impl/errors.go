package auth_api_impl

import "go.redsock.ru/rerrors"

var (
	errNoMetadataInContext   = rerrors.New("no metadata in context")
	errNoAuthorizationHeader = rerrors.New("no authorization header")
)
