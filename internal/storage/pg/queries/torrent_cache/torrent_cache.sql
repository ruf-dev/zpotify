-- name: UpsertTorrent :one
INSERT INTO torrents (
    dedup_key, info_hash, name, total_size, is_private, trackers,
    torrent_file, has_torrent_file, magnet_uri, source_indexer,
    source_guid, download_url, seeders, published_at, file_kinds
)
VALUES (
    @dedup_key, @info_hash, @name, @total_size, @is_private, @trackers,
    NULLIF(@torrent_file::BYTEA, ''::BYTEA), @has_torrent_file, @magnet_uri, @source_indexer,
    @source_guid, @download_url, @seeders, @published_at, @file_kinds::TEXT[]
)
ON CONFLICT (dedup_key) DO UPDATE
SET info_hash        = COALESCE(EXCLUDED.info_hash, torrents.info_hash),
    name             = EXCLUDED.name,
    total_size       = CASE WHEN EXCLUDED.total_size > 0 THEN EXCLUDED.total_size ELSE torrents.total_size END,
    is_private       = EXCLUDED.is_private,
    trackers         = CASE WHEN EXCLUDED.trackers = '[]'::JSONB THEN torrents.trackers ELSE EXCLUDED.trackers END,
    torrent_file     = COALESCE(EXCLUDED.torrent_file, torrents.torrent_file),
    has_torrent_file = torrents.has_torrent_file OR EXCLUDED.has_torrent_file,
    magnet_uri       = CASE WHEN EXCLUDED.magnet_uri <> '' THEN EXCLUDED.magnet_uri ELSE torrents.magnet_uri END,
    source_indexer   = CASE WHEN EXCLUDED.source_indexer <> '' THEN EXCLUDED.source_indexer ELSE torrents.source_indexer END,
    source_guid      = CASE WHEN EXCLUDED.source_guid <> '' THEN EXCLUDED.source_guid ELSE torrents.source_guid END,
    download_url     = CASE WHEN EXCLUDED.download_url <> '' THEN EXCLUDED.download_url ELSE torrents.download_url END,
    seeders          = CASE WHEN EXCLUDED.seeders <> 0 THEN EXCLUDED.seeders ELSE torrents.seeders END,
    published_at     = COALESCE(EXCLUDED.published_at, torrents.published_at),
    file_kinds       = CASE WHEN EXCLUDED.file_kinds = '{}'::TEXT[] THEN torrents.file_kinds ELSE EXCLUDED.file_kinds END
RETURNING id, dedup_key, info_hash, name, total_size, is_private, trackers, torrent_file,
    has_torrent_file, magnet_uri, source_indexer, source_guid, download_url, seeders,
    published_at, file_kinds, created_at;

-- name: SetTorrentMagnet :one
UPDATE torrents
SET magnet_uri = @magnet_uri
WHERE id = @id
RETURNING id, dedup_key, info_hash, name, total_size, is_private, trackers, torrent_file,
    has_torrent_file, magnet_uri, source_indexer, source_guid, download_url, seeders,
    published_at, file_kinds, created_at;

-- name: GetTorrentByID :one
SELECT id, dedup_key, info_hash, name, total_size, is_private, trackers, torrent_file,
    has_torrent_file, magnet_uri, source_indexer, source_guid, download_url, seeders,
    published_at, file_kinds, created_at
FROM torrents
WHERE id = @id;

-- name: SearchTorrentsByName :many
SELECT id, dedup_key, info_hash, name, total_size, is_private, trackers, torrent_file,
    has_torrent_file, magnet_uri, source_indexer, source_guid, download_url, seeders,
    published_at, file_kinds, created_at
FROM torrents
WHERE name ILIKE '%' || @query::TEXT || '%'
ORDER BY has_torrent_file DESC, published_at DESC NULLS LAST, id DESC
LIMIT 100;

-- name: DeleteTorrentFilesByTorrentID :exec
DELETE FROM torrent_files
WHERE torrent_id = @torrent_id;

-- name: InsertTorrentFile :exec
INSERT INTO torrent_files (torrent_id, path, size_bytes, kind, extension)
VALUES (@torrent_id, @path, @size_bytes, @kind, @extension);

-- name: EnqueueTorrentFetchJob :one
INSERT INTO torrent_fetch_jobs (dedup_key, torrent_id)
VALUES (@dedup_key, @torrent_id)
ON CONFLICT (dedup_key) DO UPDATE
SET status = CASE WHEN torrent_fetch_jobs.status = 'failed' THEN 'pending' ELSE torrent_fetch_jobs.status END,
    attempts = CASE WHEN torrent_fetch_jobs.status = 'failed' THEN 0 ELSE torrent_fetch_jobs.attempts END,
    updated_at = CASE WHEN torrent_fetch_jobs.status = 'failed' THEN NOW() ELSE torrent_fetch_jobs.updated_at END
RETURNING id, dedup_key, torrent_id, status, attempts, error, created_at, updated_at;

-- name: ClaimNextTorrentFetchJob :one
UPDATE torrent_fetch_jobs
SET status = 'running',
    updated_at = NOW()
WHERE id = (
    SELECT id
    FROM torrent_fetch_jobs
    WHERE status = 'pending'
       OR (status = 'running' AND updated_at < NOW() - INTERVAL '2 minutes')
    ORDER BY id
    LIMIT 1
    FOR UPDATE SKIP LOCKED
)
RETURNING id, dedup_key, torrent_id, status, attempts, error, created_at, updated_at;

-- name: MarkTorrentFetchJobDone :exec
UPDATE torrent_fetch_jobs
SET status = 'done',
    error = '',
    updated_at = NOW()
WHERE id = @id;

-- name: MarkTorrentFetchJobFailed :exec
UPDATE torrent_fetch_jobs
SET status = CASE WHEN attempts + 1 >= @max_attempts THEN 'failed' ELSE 'pending' END,
    attempts = attempts + 1,
    error = @error,
    updated_at = NOW()
WHERE id = @id;
