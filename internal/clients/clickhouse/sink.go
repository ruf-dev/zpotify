package clickhouse

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"time"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service/service_errors"
	"go.zpotify.ru/zpotify/internal/utils"
)

const insertColumns = "event_id, reporter_id, session_id, revision, user_id, event_type, song_id, file_id, " +
	"song_title, artist_names, artist_uuids, source_type, source_id, listened_ms, position_ms, duration_ms, " +
	"end_reason, client_type, client_version, timezone_offset_minutes, occurred_at, received_at, schema_version"

var identifierPattern = regexp.MustCompile(`^[A-Za-z_][A-Za-z0-9_]*$`)

type Config struct {
	Url      string
	Database string
	Table    string
	User     string
	Password string
	Timeout  time.Duration
}

type Sink struct {
	client   *http.Client
	endpoint *url.URL
	database string
	table    string
	user     string
	password string
}

func New(cfg Config, client *http.Client) (*Sink, error) {
	endpoint, err := url.ParseRequestURI(cfg.Url)
	if err != nil {
		return nil, rerrors.Wrap(err, "error parsing clickhouse url")
	}
	if (endpoint.Scheme != "http" && endpoint.Scheme != "https") || endpoint.Host == "" {
		return nil, rerrors.Wrap(ErrInvalidConfig, "error validating clickhouse url")
	}
	if !identifierPattern.MatchString(cfg.Database) || !identifierPattern.MatchString(cfg.Table) {
		return nil, rerrors.Wrap(ErrInvalidConfig, "error validating clickhouse identifiers")
	}
	if client == nil {
		return nil, rerrors.Wrap(ErrInvalidConfig, "error validating clickhouse http client")
	}

	httpClient := *client
	if cfg.Timeout > 0 {
		httpClient.Timeout = cfg.Timeout
	}

	sink := &Sink{
		client:   &httpClient,
		endpoint: endpoint,
		database: cfg.Database,
		table:    cfg.Table,
		user:     cfg.User,
		password: cfg.Password,
	}
	return sink, nil
}

func (s *Sink) Write(ctx context.Context, events []domain.PlaybackEvent) error {
	if len(events) == 0 {
		return nil
	}

	var body bytes.Buffer
	encoder := json.NewEncoder(&body)
	for _, event := range events {
		row := toRow(event)
		err := encoder.Encode(row)
		if err != nil {
			return rerrors.Wrap(err, "error encoding clickhouse event")
		}
	}

	endpoint := *s.endpoint
	query := endpoint.Query()
	query.Set("query", fmt.Sprintf("INSERT INTO %s.%s (%s) FORMAT JSONEachRow", s.database, s.table, insertColumns))
	endpoint.RawQuery = query.Encode()

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint.String(), &body)
	if err != nil {
		return rerrors.Wrap(err, "error creating clickhouse request")
	}
	req.Header.Set("Content-Type", "application/json")
	if s.user != "" {
		req.SetBasicAuth(s.user, s.password)
	}

	response, err := s.client.Do(req) //nolint:bodyclose // response body is closed through the project close helper
	if err != nil {
		return rerrors.Wrap(err, "error writing clickhouse events")
	}
	defer utils.CloseWithLog(response.Body, "clickhouse response body")

	_, _ = io.Copy(io.Discard, response.Body)
	if response.StatusCode < http.StatusOK || response.StatusCode >= http.StatusMultipleChoices {
		if response.StatusCode >= http.StatusBadRequest && response.StatusCode < http.StatusInternalServerError &&
			response.StatusCode != http.StatusTooManyRequests {
			return rerrors.Wrap(service_errors.ErrPlaybackSinkRejected, fmt.Sprintf("clickhouse status: %d", response.StatusCode))
		}
		return rerrors.Wrap(ErrUnexpectedStatus, fmt.Sprintf("unexpected status: %d", response.StatusCode))
	}
	return nil
}

type playbackEventRow struct {
	EventId               string   `json:"event_id"`
	ReporterId            string   `json:"reporter_id"`
	SessionId             string   `json:"session_id"`
	Revision              uint32   `json:"revision"`
	UserId                int64    `json:"user_id"`
	EventType             string   `json:"event_type"`
	SongId                int64    `json:"song_id"`
	FileId                int64    `json:"file_id"`
	SongTitle             string   `json:"song_title"`
	ArtistNames           string   `json:"artist_names"`
	ArtistUuids           []string `json:"artist_uuids"`
	SourceType            string   `json:"source_type"`
	SourceId              string   `json:"source_id"`
	ListenedMs            uint64   `json:"listened_ms"`
	PositionMs            uint64   `json:"position_ms"`
	DurationMs            uint64   `json:"duration_ms"`
	EndReason             string   `json:"end_reason"`
	ClientType            string   `json:"client_type"`
	ClientVersion         string   `json:"client_version"`
	TimezoneOffsetMinutes int32    `json:"timezone_offset_minutes"`
	OccurredAt            string   `json:"occurred_at"`
	ReceivedAt            string   `json:"received_at"`
	SchemaVersion         uint32   `json:"schema_version"`
}

func toRow(event domain.PlaybackEvent) playbackEventRow {
	artistUuids := make([]string, 0, len(event.ArtistUuids))
	for _, artistUuid := range event.ArtistUuids {
		artistUuids = append(artistUuids, artistUuid.String())
	}

	row := playbackEventRow{
		EventId:               event.EventId,
		ReporterId:            event.ReporterUuid.String(),
		SessionId:             event.SessionUuid.String(),
		Revision:              event.Revision,
		UserId:                event.UserId,
		EventType:             event.Type.String(),
		SongId:                event.SongId,
		FileId:                event.FileId,
		SongTitle:             event.SongTitle,
		ArtistNames:           event.ArtistNames,
		ArtistUuids:           artistUuids,
		SourceType:            event.SourceType.String(),
		SourceId:              event.SourceId,
		ListenedMs:            event.ListenedMs,
		PositionMs:            event.PositionMs,
		DurationMs:            event.DurationMs,
		EndReason:             event.EndReason.String(),
		ClientType:            event.ClientType.String(),
		ClientVersion:         event.ClientVersion,
		TimezoneOffsetMinutes: event.TimezoneOffsetMinutes,
		OccurredAt:            formatTime(event.OccurredAt),
		ReceivedAt:            formatTime(event.ReceivedAt),
		SchemaVersion:         event.SchemaVersion,
	}
	return row
}

func formatTime(value time.Time) string {
	return value.UTC().Format("2006-01-02 15:04:05.000")
}
