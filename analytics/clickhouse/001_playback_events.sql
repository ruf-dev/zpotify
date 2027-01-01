CREATE DATABASE IF NOT EXISTS zpotify_analytics;

CREATE TABLE IF NOT EXISTS zpotify_analytics.playback_events
(
    event_id               String,
    reporter_id            UUID,
    session_id             UUID,
    revision               UInt32,
    user_id                Int64,
    event_type             Enum8('started' = 1, 'progress' = 2, 'finished' = 3),
    song_id                Int64,
    file_id                Int64,
    song_title             String,
    artist_names           String,
    artist_uuids           Array(UUID),
    source_type            LowCardinality(String),
    source_id              String,
    listened_ms            UInt64,
    position_ms            UInt64,
    duration_ms            UInt64,
    end_reason             LowCardinality(String),
    client_type            Enum8('android' = 1, 'web' = 2, 'desktop' = 3),
    client_version         LowCardinality(String),
    timezone_offset_minutes Int16,
    occurred_at            DateTime64(3, 'UTC'),
    received_at            DateTime64(3, 'UTC'),
    schema_version         UInt32
)
ENGINE = ReplacingMergeTree(revision)
ORDER BY (user_id, session_id);
