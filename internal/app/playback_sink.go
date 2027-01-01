package app

import (
	"context"
	"net/http"
	"strings"

	"go.redsock.ru/rerrors"

	clickhouseclient "go.zpotify.ru/zpotify/internal/clients/clickhouse"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/service"
)

type noopPlaybackSink struct{}

func (noopPlaybackSink) Write(context.Context, []domain.PlaybackEvent) error {
	return nil
}

func newPlaybackSink(cfg clickhouseclient.Config, client *http.Client) (service.PlaybackEventSink, error) {
	if strings.TrimSpace(cfg.Url) == "" {
		sink := noopPlaybackSink{}
		return sink, nil
	}
	sink, err := clickhouseclient.New(cfg, client)
	if err != nil {
		return nil, rerrors.Wrap(err, "error creating clickhouse sink")
	}
	return sink, nil
}
