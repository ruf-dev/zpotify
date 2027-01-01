package analytics

import _ "embed"

//go:embed clickhouse/001_playback_events.sql
var PlaybackEventsSchemaSQL string
