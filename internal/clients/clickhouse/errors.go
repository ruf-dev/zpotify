package clickhouse

import "go.redsock.ru/rerrors"

var (
	ErrInvalidConfig    = rerrors.New("invalid clickhouse configuration")
	ErrUnexpectedStatus = rerrors.New("unexpected clickhouse response status")
)
