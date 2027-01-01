# Listening statistics and playback history

## External analytics

- ClickHouse is the external analytics store for listening history and future Wrapped-style aggregation. The application PostgreSQL database remains the source of truth for accounts and catalog metadata, not for analytics events.
- The initial sink writes batches directly to ClickHouse through its HTTP `JSONEachRow` interface. A later Kafka sink implements the same `PlaybackEventSink` contract and partitions by `user_id` and `session_id` to preserve per-session ordering.
- ClickHouse is authoritative for analytics history. Direct mode does not add a second analytics table in the application database.

## Delivery semantics

- Analytics is a best-effort side effect and never blocks or changes playback behavior. Users see no analytics errors.
- Clients maintain an account-scoped local outbox and retry transient failures without surfacing an error. Permanent validation failures discard the rejected event instead of retrying it forever. Batches contain at most 100 events; responses distinguish accepted, retry-later, and permanently rejected outcomes.
- The Go ingestion service authenticates the user, validates events, and returns an accepted response after handing validated events to a bounded in-process writer. A full writer queue returns retry-later so clients retain the batch.
- The direct writer retries ClickHouse failures in memory with bounded backoff. A process crash before delivery can lose acknowledged events. Kafka later supplies the durable transport without changing client or sink contracts.
- Playback collectors send `started`, cumulative `progress` every 30 seconds of actual playing, and `finished` immediately on completion, track change, error, logout, or shutdown. Paused and buffering time does not count. Seeking does not start another session; replaying a song does.

## Event identity and schema

- `reporter_id` is an opaque UUID generated per account and client installation. `session_id` is a new UUID per track activation. `revision` increases monotonically within that session.
- `event_id` is `<reporter_id>:<session_id>:<revision>` and is unique per user. `client_type` and `client_version` are metadata only: app upgrades or retries after an upgrade must not change event identity or cause duplicates.
- Events carry `user_id`, `song_id`, `file_id`, title and artist snapshots for deleted-content history, source identity, actual cumulative listened milliseconds, position and duration milliseconds, end reason, client type/version, timezone offset, client occurrence time, server receipt time, and schema version.
- Identifiers are validated and bounded: reporter/session IDs use UUIDs; event IDs are at most 128 characters; titles at most 256 characters; artist snapshots at most 2048 characters; app versions at most 32 characters; timezone offsets are within ±14 hours. Playback counters are bounded to 31 days per session. Timestamps may not be more than 24 hours in the future.
- ClickHouse deduplicates retries by event identity and collapses revisions to the latest state per session. Table `zpotify_analytics.playback_events` uses `ReplacingMergeTree(revision)` ordered by `(user_id, session_id)` in a **single partition** (no monthly partition key, because monthly partitions prevent cross-month sessions from merging/collapsing). Reads that need immediate consistency use `FINAL`. Listening minutes sum actual listened time. A qualified play reaches 30 seconds or completes a shorter track. History and Wrapped queries remain per user.

## Local development and schema

- `docker-compose.yaml` exposes ClickHouse HTTP on `localhost:18123` and mounts `analytics/clickhouse/` for first-time schema initialization. Development ingestion defaults to `zpotify_analytics.playback_events` with the `default` user and no password; production credentials remain environment-specific secrets.
- Start the local dependency explicitly with `docker compose up clickhouse` (the compose service sets `CLICKHOUSE_SKIP_USER_SETUP=1` so the passwordless `default` user accepts HTTP connections from the host). The development server is started separately through the existing project workflow; the analytics agent must not start either service during verification unless explicitly asked by the user.
- When `clickhouse_url` is empty (the default in `config/config.yaml`, template, and skeleton), app startup uses a no-op playback sink so missing ClickHouse never blocks backend or e2e startup and analytics stays a best-effort side effect. Setting `clickhouse_url` (or `ENVIRONMENT_CLICKHOUSE_URL`) enables real ClickHouse delivery. `tests/config/config.yaml` points e2e tests at `http://localhost:18123`.
- `Test_PlaybackEventsE2E` in `tests/playback_events_test.go` exercises authenticated `POST /api/playback/events` end-to-end into ClickHouse and asserts `ACCEPTED`/`REJECTED` statuses, retry-duplicate and revision collapse via `FINAL`, and cross-month session collapse. It skips automatically when ClickHouse is not reachable on `localhost:18123` so CI without a ClickHouse service stays green; `tests/config/config.yaml` still lets the shared test app start when ClickHouse is offline.
- For an existing ClickHouse volume, apply new idempotent schema files through `clickhouse-client --multiquery < analytics/clickhouse/001_playback_events.sql` or the deployment's schema-management path. Query with `FINAL` or collapse by `user_id` and `session_id` when a read must observe the latest revision before background merges finish.

## Privacy and lifecycle

- Listening events are private to their account and are deleted when that account is deleted. Do not collect IP addresses, precise device fingerprints, or location data.
- Unsent events persist locally across process restarts and app upgrades. Logout clears the local outbox and playback state after a final best-effort flush; unrecoverable session expiry does the same.
- History and Wrapped APIs are served through Go with user authentication. Clients never receive ClickHouse credentials.

## Delivery scope (2027-01-01)

- Implemented now: web playback reporter (localStorage outbox per account, persistent per-account `reporter_id`, 30s progress cadence, explicit end reasons on completion/track change/error/logout/session expiry, backoff retry and permanent-failure discard), `PlaybackAPI.ReportEvents` ingestion over gRPC/REST with per-event `ACCEPTED`/`RETRY_LATER`/`REJECTED` results, bounded background writer with exponential backoff and graceful-shutdown drain, and ClickHouse HTTP `JSONEachRow` sink.
- In progress for this release: native Android playback-event collector (account-scoped persistent outbox, 30s progress cadence, explicit end reasons, flush on logout/session expiry), History read API (`PlaybackAPI.GetPlaybackHistory`, served from ClickHouse with `FINAL` collapsed to latest revision per `(user_id, session_id)`, `occurred_at DESC`, opaque `page_token` pagination, `limit` default 50 max 200, strictly scoped to the authenticated user), and web History page (sidebar History entry; reverse-chronological feed with device-change divider bars by `reporter_id`, device filter, loading/empty/error-with-retry states). Backend applies `analytics/clickhouse/001_playback_events.sql` idempotently at startup when `clickhouse_url` is set; best-effort and never blocks playback. The `client_type` enum includes `android = 1`, `web = 2`, `desktop = 3`.
- Deferred to later slices: Wrapped/yearly aggregate APIs and UI, wiring ClickHouse user-purge (`ALTER TABLE ... DELETE WHERE user_id = ...`) into an account-deletion flow (backend currently exposes no account-deletion RPC), and Kafka transport. Pause does not emit `finished`; playback continues the same session on resume.
