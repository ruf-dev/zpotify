package clickhouse

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"strings"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/analytics"
	"go.zpotify.ru/zpotify/internal/utils"
)

const (
	schemaDefaultDatabase = "zpotify_analytics"
	schemaDefaultTable    = "playback_events"
	schemaQualifiedTable  = schemaDefaultDatabase + "." + schemaDefaultTable
)

var schemaIdentifierPattern = regexp.MustCompile(`^[A-Za-z0-9_]+$`)

func buildSchemaStatements(database, table string) ([]string, error) {
	if !schemaIdentifierPattern.MatchString(database) || !schemaIdentifierPattern.MatchString(table) {
		return nil, rerrors.Wrap(ErrInvalidConfig, "error validating clickhouse identifiers")
	}
	qualifiedTable := database + "." + table
	schema := strings.ReplaceAll(analytics.PlaybackEventsSchemaSQL, schemaQualifiedTable, qualifiedTable)
	schema = strings.ReplaceAll(schema, "CREATE DATABASE IF NOT EXISTS "+schemaDefaultDatabase, "CREATE DATABASE IF NOT EXISTS "+database)
	parts := strings.Split(schema, ";")
	statements := make([]string, 0, len(parts)+1)
	for _, part := range parts {
		trimmed := strings.TrimSpace(part)
		if trimmed == "" {
			continue
		}
		statements = append(statements, trimmed)
	}
	alter := fmt.Sprintf("ALTER TABLE %s MODIFY COLUMN client_type Enum8('android' = 1, 'web' = 2, 'desktop' = 3)", qualifiedTable)
	statements = append(statements, alter)
	return statements, nil
}

func (s *Sink) EnsureSchema(ctx context.Context) error {
	statements, err := buildSchemaStatements(s.database, s.table)
	if err != nil {
		return rerrors.Wrap(err, "error building clickhouse schema")
	}
	for _, statement := range statements {
		err = s.executeSchemaStatement(ctx, statement)
		if err != nil {
			return rerrors.Wrap(err, "error ensuring clickhouse schema")
		}
	}
	return nil
}

func (s *Sink) executeSchemaStatement(ctx context.Context, statement string) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, s.endpoint.String(), strings.NewReader(statement))
	if err != nil {
		return rerrors.Wrap(err, "error creating schema request")
	}
	if s.user != "" {
		req.SetBasicAuth(s.user, s.password)
	}
	response, err := s.client.Do(req) //nolint:bodyclose // closed by helper
	if err != nil {
		return rerrors.Wrap(err, "error executing schema request")
	}
	defer utils.CloseWithLog(response.Body, "clickhouse schema response body")
	_, _ = io.Copy(io.Discard, response.Body)
	if response.StatusCode < http.StatusOK || response.StatusCode >= http.StatusMultipleChoices {
		return rerrors.Wrap(ErrUnexpectedStatus, fmt.Sprintf("unexpected status: %d", response.StatusCode))
	}
	return nil
}
