# Cross-play (cross-device playback sync)

## Feature flag and contract

- Cross-play is controlled by the Matreshka environment flag `cross_play_enabled` (default `false`; `CROSS_PLAY_ENABLED=true` or `ENVIRONMENT_CROSS_PLAY_ENABLED=true` enables it). It is independent of listening statistics.
- When disabled, `PlaybackAPI.GetPlaybackCapabilities` returns `enabled = false` and sync methods fail with `FailedPrecondition`. Clients query capabilities before showing cross-play controls and hide them when disabled or on error.
- One `PlaybackAPI` gRPC service and gateway route prefix `/api/playback/` serve both cross-play sync RPCs and listening-stats RPCs. `PlaybackClientType` wire values are `ANDROID = 1`, `WEB = 2`, `DESKTOP = 3`.

## Streams and ownership

- A user may have multiple independent playback streams (one current stream per device installation). Publishing stream state never stops or modifies another device's local playback.
- A stream is bound to its owner device: `device_id` and `stream_id` are persistent UUIDs per client installation (stored locally, not per track). `client_seq` is a monotonically increasing integer persisted with the stream identity across restarts so stale reports are rejected across app restarts. `device_name` is a human-readable device/browser label.
- Stream state carries `file_id`, optional `song_id`, `position_ms`, `is_playing`, and the playback `queue` (`file_id`, optional `song_id`, `current_index`, `context_type`, `context_id`).
- Clients report state on track, play/pause, queue, and seek changes, plus a periodic position refresh roughly every 5 seconds while active, and close their stream (`ClosePlaybackStream`) on logout where practical.

## Live watch and commands

- Clients maintain `WatchPlayback` for their `device_id` with reconnect backoff and token refresh on authentication failure. Web consumes the grpc-gateway streaming response with a streaming `fetch` reader; Android uses a coroutine gRPC call without the unary 15-second deadline.
- Clients apply explicit `PlaybackCommand` events only, and only when addressed to their own `device_id` / `target_stream_id` and not expired (`expires_at`). `command_id` values are deduplicated in memory. `last_applied_command_id` is reported back in subsequent state reports. Stream upserts and snapshots never auto-apply to local audio.
- Supported commands: `PLAY`, `PAUSE`, `NEXT`, `PREVIOUS`, `SEEK` (`position_ms`), `PLAY_QUEUE` (load queue at `current_index` and play from `position_ms`). When a queue is received, the client resolves playable tracks/metadata from catalog/file IDs via existing song/file APIs before starting playback.

## Device picker UX (approved 2027-01-01)

- Entry point: a Devices (monitor/speaker) button in the web player bar and a Devices icon in the Android expanded player top bar. Visible only when cross-play capability is enabled.
- Lists the user's streams (online devices first; shows current track title when known, playing/paused state, and a "This device" marker for the local stream).
- Per-stream controls are explicit user actions: Play/Pause toggle, Next, Previous, Seek, and **Play on this device** (loads the selected stream's queue/index/position into the local player). Selecting a stream or sending a command never automatically pauses local audio.

## Storage: L1 + optional Redis L2

- L1 in-memory LRU store with subscription fanout is the live source of truth for stream fanout and command subscriptions; cross-play never blocks on Redis.
- When a Matreshka `data_sources` Redis entry is configured and reachable, an L2 Redis store asynchronously write-behind persists stream state (upserts and removals/closes) and serves read-through on L1 miss after restart. Activity TTL bounds L2 keys. `ReportPlaybackState` is never blocked on Redis writes.
- When Redis is unconfigured or unavailable, cross-play runs L1-only with a warning log and reconnects in the background. Redis L2 stores stream state only; command delivery in the single-node deployment stays on L1 subscriptions.

## Playback statistics independence

- Listening-stat event collection (`PlaybackReporter` on web, native collector on Android) continues on the local device regardless of whether playback is local or being viewed remotely, using the existing `PlaybackAPI.ReportEvents` contract.
