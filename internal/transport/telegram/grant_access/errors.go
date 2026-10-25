package grant_access

import "go.redsock.ru/rerrors"

var (
	errMissingUserIdArgument = rerrors.New("missing user id argument")
)
