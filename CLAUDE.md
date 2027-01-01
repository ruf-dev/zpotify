# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**zpotify** is a Spotify-like music streaming service with a Go backend, React/TypeScript web frontend, and native Kotlin/Compose Android client. The backend
exposes both gRPC and REST (via grpc-gateway) APIs, backed by PostgreSQL, with Telegram bot integration.

Android source is `pkg/client/ZpotifyAndroid/`; see its `AGENTS.md` and README for module rules and commands. Shared web/Android
brand tokens live in `pkg/client/design-tokens/`.

## Product decisions

The product-decision index is `docs/product_decisions/index.md`. Read every relevant topic before planning or changing
user-visible behavior. Android and cross-client mobile decisions are in `docs/product_decisions/mobile.md`.

## MVP workflow

- Migrate one user-visible screen at a time: Home first, then Player. Finish and verify each screen before starting the next.
- Use the dedicated Grep and Glob tools for source navigation.
- Keep MVP process lightweight: do not create or update Trello cards unless the user explicitly asks.
- Do not hand off intermediate UI for review. Follow the Android visual-parity checklist in `pkg/client/ZpotifyAndroid/AGENTS.md` and hand off only when screenshots, videos, and device checks are ready.

## Commit Message Convention

Commit messages must follow `[Area] Category: description`:

- `Area` — the part of the system changed, e.g. `Sidebar`, `Player`, `Auth`. Free-form, pick per commit.
- `Category` — either a fixed keyword (`bug fixed`, `refactor`, `docs`, `chore`, `perf`), or for feature work, a
  Capitalized sub-area/feature name instead of the literal word "feature" (e.g. `Player`, `Sidebar`).

Examples:

```
[Sidebar] bug fixed: sidebar overlapping player bar
[Player] Caching: added scroll and search to cached-songs accordion
```

This is enforced automatically by a `PreToolUse` hook in `.claude/settings.json` (`.claude/hooks/validate-commit-msg.py`),
which blocks non-conforming `git commit` calls. Since `.claude/settings.json` is committed to the repo, no per-clone
activation step is needed.

## Common Commands

### Backend (Go)

```bash
go build -v ./...  # Build all packages
go test ./...      # Run all tests
rscli project tidy # Generate configs structs after changing config.yaml
```

### Code Generation

```bash
make         # Runs code gen (proto + sql) + linters for server and client
make lint    # Runs linters for server and client
make codegen # Runs code gen (proto + sql + client side proto)  
```

### Frontend

Look for CLAUDE.md inside pkg/client/ZpotifyUI

### Run modes (one at a time, both on :8087)

```bash
make serve    # desktop: Go API + Vite dev server with HMR on :15173 (proxies /api and /wapi to :8087)
make serve-rc # rc: production UI bundle embedded in the Go binary, served on :8087
```

Two hooks, wired in the untracked `.claude/settings.local.json`: a `SessionStart` hook
(`.claude/hooks/check-service-restart.sh`) reports whether :8087 is busy and asks which mode to start;
a `Stop` hook (`.claude/hooks/rebuild-restart-on-stop.sh`) restarts the running mode when source changed
since it was last started -- desktop restarts only for Go/config changes (the UI hot-reloads), rc rebuilds
the UI and restarts for any Go/config/UI change. It never starts a service that is not running; free :8087
(and :15173 for desktop) before switching modes.

### Docker / Local Dev

```bash
docker compose up          # Start PostgreSQL (15432), proxy (8085), Prowlarr (9696) + FlareSolverr (8191)
make build-local-container # Build Docker image locally
```

## Architecture

### Request Flow

```
Client → gRPC or HTTP/REST (:80)
  → internal/transport/*_api_impl (gRPC handlers)
  → internal/service/v1/ (business logic)
  → internal/storage/pg/ (SQLC queries against PostgreSQL)
```

REST is provided by **grpc-gateway** mounted at `/api`. The frontend is served by the Go backend from
`internal/transport/web/`.

### Media Serving (not the Go backend)

Audio and image bytes are served by nginx, never streamed by the Go binary. Config lives in `.verv/`:
`resources.yaml` declares the `media-server` nginx (serves the shared `/data` volume, root `/data/nginx`, with `Range`
support); `template/ingress.conf` routes `*.mp3|ogg|flac|m4a|...` and `*.jpg|png|webp|...` to `zpotify-media` and
everything else (`/`, `/api`) to `zpotify-api`; `template/media-server.conf` is the media nginx config.
`AudioService.Get` in `internal/service/v1/song_service.go` is intentionally a stub (body commented out) — do not
"restore" it. Anything that changes where content lives must be reflected in these nginx configs.

Multi-storage: files are local-first. The edge asks the media nginx (local disk) first; on a 404 it falls back
(`error_page 404 = @remote_media`) to the Go endpoint `GET|HEAD /wapi/media/<path>` (unauthenticated, resolved by
`MediaService` through `files_meta.storage_id` + `StorageRegistry`). For a file on S3/WebDAV/Google Drive Go answers an
empty 200 with `X-Accel-Redirect: /_remote`, `X-Remote-Url` and `X-Remote-Authorization`; nginx then streams the remote
object itself from the internal `/_remote` location (client `Range` is forwarded), so bytes never pass through Go.
Go owns resolving a path to a remote target; nginx owns fetching and streaming it.

### Key Layers

**`internal/app/`** — App wiring: initializes config, database, gRPC/HTTP listeners, services, and background workers.

**`internal/service/v1/`** — Business logic services: `AudioService`, `UserService`, `AuthService`, `PlaylistService`,
`ArtistsService`, `FileService`. Service interfaces are in `internal/service/service.go`.

**`internal/transport/`** — gRPC handler implementations (one subdirectory per service group). Also contains `wapi/` for
any direct HTTP handlers and `web/` for the embedded React frontend.

**`internal/storage/`** — Database access. SQLC-generated code lives in `internal/storage/pg/`. File storage abstraction
is in `internal/storage/file_storage_providers/`.

**`internal/middleware/`** — gRPC interceptors (auth, user context injection).

**`api/grpc/`** — Proto source files. Generated Go code goes to `internal/api/server/zpotify_api/`. Swagger docs go to
`pkg/docs/swaggers/`.

**`migrations/`** — Goose migration files. Applied on startup via the configured migrations folder.

### Code Generation

Proto generation is configured in **`moti.yaml`** and run via `make gen`. This produces:

- `*.pb.go` — protobuf message types
- `*_grpc.pb.go` — gRPC service stubs
- `*.pb.gw.go` — grpc-gateway REST bridge
- `*.swagger.json` — OpenAPI v2 docs

SQL queries are in `internal/storage/pg/queries/*.sql`; SQLC regenerates Go from these. Each domain area gets its own
subdirectory and `sqlc.yaml` entry (e.g. `queries/garbage_collector/` → package `garbage_collector_q`).

**Never hand-edit generated files** (`*.pb.go`, `*.pb.gw.go`, `*_grpc.pb.go`, SQLC output). Regenerate instead.

### SQL Query Rules

- **Always use SQLC for simple queries** — fixed SELECT/INSERT/UPDATE/DELETE with no optional clauses. Write the SQL in
  `internal/storage/pg/queries/<domain>/<domain>.sql`, add a `sqlc.yaml` section, run `sqlc generate`, and use the
  generated querier in the storage struct. Never write raw `db.QueryContext` / `db.ExecContext` calls for simple
  queries.
- **Use versioned DB views for multi-table reads** — when a query JOINs multiple tables, create a view migration named
  `<name>_v1` (e.g. `song_base_view_v1`) and query the view via SQLC. Bump the version number (`_v2`, `_v3`, …) instead
  of altering the existing view, so existing queries remain stable.
- **Use `github.com/Masterminds/squirrel` for complex queries with optional fields** — when clauses are built
  dynamically (optional filters, variable ORDER BY, pagination with optional limits), use squirrel's builder with
  `.PlaceholderFormat(sq.Dollar)` and pass the resulting SQL + args to `db.QueryContext`. Never hand-concatenate SQL
  strings with optional fragments.

### Configuration

Runtime config is YAML-based (matreshka framework). Dev config: `config/dev.yaml`. Key settings:

- Server port: 80 (gRPC + HTTP gateway)
- PostgreSQL: `localhost:15432`, user `zpotify`, db `zpotify_db` (local Docker)
- Local file storage path: `/data`
- `debug_auth` flag to bypass auth in development

### Frontend

React 18 + TypeScript, built with Vite. State: Zustand. Backend calls via **gRPC-web**. After `npm run build:ui`, the
built `dist/` is copied into the Go backend for serving.

Frontend source: `pkg/client/ZpotifyUI/src/`. API client processes live in `src/processes/`.

## Testing Changes

- **Never self-test by starting the backend server, running docker compose, or exercising the app end-to-end.** There is
  usually already a dev instance running (check `lsof -i :8087` before assuming otherwise) — starting a second one can
  bind-fail, fight over the same DB, or interfere with the user's live session.
- Verification you *can* do yourself: `go build`, `go test`, `go vet`, `golangci-lint run`, `bun run build`, `bun lint`,
  and — for new migrations — `goose -dir migrations up` / `down` against the already-running dev DB (safe, idempotent,
  doesn't touch a running server process).
- For anything that requires exercising the running app (manual UI flows, API calls against a live server), do not run
  it yourself. Instead, write out a concrete manual test plan (steps, expected results, edge cases) and hand it to the
  user to run themselves.

## Go Coding Rules

- **Always use `utils.CloseWithLog(c, "subject")` for deferred closes** instead of inline `defer c.Close()` or manual
  close-with-error-log patterns. The function is at `internal/utils/closer.go` (`go.zpotify.ru/zpotify/internal/utils`).
- **Never create struct/value literals inline in a function call.** Always assign to a named variable first, then pass
  the variable. Example — wrong: `foo(Bar{X: 1})`; correct: `bar := Bar{X: 1}; foo(bar)`.
- **NEVER check function errors inline:** use `if err := func(); err != nil` — always split into a separate assignment (
  `err := func()`) followed by `if err != nil` on the next line.
- **Never return an error unwrapped** — always wrap with `rerrors.Wrap(err)` or `rerrors.Wrap(err, "context message")`.
  This applies everywhere: transaction callbacks, helper functions, and public methods alike.
- **Never call one public method from another on the same struct** — if two public methods share logic, extract a
  private helper and call it from both independently.
