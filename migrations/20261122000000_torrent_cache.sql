-- +goose Up
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE torrents
(
    id               BIGSERIAL PRIMARY KEY,
    dedup_key        TEXT        NOT NULL UNIQUE,
    info_hash        TEXT,
    name             TEXT        NOT NULL,
    total_size       BIGINT      NOT NULL DEFAULT 0,
    is_private       BOOLEAN     NOT NULL DEFAULT FALSE,
    trackers         JSONB       NOT NULL DEFAULT '[]'::JSONB,
    torrent_file     BYTEA,
    has_torrent_file BOOLEAN     NOT NULL DEFAULT FALSE,
    magnet_uri       TEXT        NOT NULL DEFAULT '',
    source_indexer   TEXT        NOT NULL DEFAULT '',
    source_guid      TEXT        NOT NULL DEFAULT '',
    download_url     TEXT        NOT NULL DEFAULT '',
    seeders          BIGINT      NOT NULL DEFAULT 0,
    published_at     TIMESTAMPTZ,
    file_kinds       TEXT[]      NOT NULL DEFAULT '{}',
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX torrents_info_hash_idx ON torrents (info_hash);
CREATE INDEX torrents_name_trgm_idx ON torrents USING GIN (name gin_trgm_ops);

CREATE TABLE torrent_files
(
    id         BIGSERIAL PRIMARY KEY,
    torrent_id BIGINT      NOT NULL REFERENCES torrents (id) ON DELETE CASCADE,
    path       TEXT        NOT NULL,
    size_bytes BIGINT      NOT NULL,
    kind       TEXT        NOT NULL,
    extension  TEXT        NOT NULL DEFAULT ''
);

CREATE INDEX torrent_files_torrent_id_idx ON torrent_files (torrent_id);

CREATE TABLE torrent_fetch_jobs
(
    id         BIGSERIAL PRIMARY KEY,
    dedup_key  TEXT        NOT NULL UNIQUE,
    torrent_id BIGINT      NOT NULL REFERENCES torrents (id) ON DELETE CASCADE,
    status     TEXT        NOT NULL DEFAULT 'pending',
    attempts   INT         NOT NULL DEFAULT 0,
    error      TEXT        NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX torrent_fetch_jobs_status_idx ON torrent_fetch_jobs (status);

-- +goose Down
DROP TABLE torrent_fetch_jobs;
DROP TABLE torrent_files;
DROP TABLE torrents;
