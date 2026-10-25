package postgres

import "go.redsock.ru/rerrors"

var errSchemaDoesNotExist = rerrors.New("schema does not exist - create it before running migrations")
