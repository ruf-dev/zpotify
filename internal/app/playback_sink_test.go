package app

import (
	"context"
	"net/http"
	"testing"

	"github.com/stretchr/testify/require"

	clickhouseclient "go.zpotify.ru/zpotify/internal/clients/clickhouse"
	"go.zpotify.ru/zpotify/internal/domain"
)

func Test_NewPlaybackSinkEmptyURLIsNoOp(t *testing.T) {
	cfg := clickhouseclient.Config{Url: "  "}
	client := &http.Client{}
	sink, err := newPlaybackSink(cfg, client)
	require.NoError(t, err)

	events := []domain.PlaybackEvent{{EventId: "ignored"}}
	err = sink.Write(context.Background(), events)
	require.NoError(t, err)
}

func Test_NewPlaybackSinkRejectsInvalidNonEmptyURL(t *testing.T) {
	cfg := clickhouseclient.Config{Url: "not-a-url", Database: "zpotify_analytics", Table: "playback_events"}
	client := &http.Client{}
	sink, err := newPlaybackSink(cfg, client)
	require.Error(t, err)
	require.Nil(t, sink)
}
