# Zpotify Android

Read `docs/product_decisions/mobile.md` before changing user-visible behavior. Load `~/.agents/profiles/developer/50-android.md` for reusable Android rules.

## Project boundaries

- Native Kotlin + Jetpack Compose, single Activity, Material 3, Hilt, coroutines/Flow, ViewModels with immutable UI state and unidirectional data flow.
- Product flavors are `dev` and `prod` in the `environment` dimension. Dev uses application ID `ru.zpotify.dev` and the visible name `Zpotify Dev`; prod uses `ru.zpotify` and `Zpotify`. Supported app variants are `devDebug`, `devRelease`, and `prodRelease`; `prodDebug` is disabled.
- minSdk 26; compile/target SDK use the current stable version recorded in module build files and the version catalog.
- Modules: `app`, `core:data`, `core:network`, `core:designsystem`, `core:testing`, `feature:auth`, `feature:home`, `feature:playlist`, `feature:player`, `feature:search`, `feature:downloads`, `feature:artist`, and `feature:upload`.
- Dependency direction is `app` → `feature:*` → `core:*`. Features never depend on another feature's implementation. Add a domain layer only when reused business logic justifies it.
- Generate gRPC-Kotlin clients from the monorepo `api/grpc/*.proto` and locked `proto_modules` imports; never copy protos into Android or edit generated sources.
- Use `pkg/client/design-tokens/` as the source of shared web/Android brand tokens. Regenerate outputs after token changes; never edit generated CSS/Kotlin directly.
- Zpotify dark theme and shared motion mapping live in `core:designsystem` outside the generated `tokens/` package. Feature code references tokens rather than raw colors, dimensions, durations, or easing values.
- Large animated artwork uses native vector drawables loaded synchronously before entrance. Slide fully rendered assets at full opacity; avoid runtime-gradient or alpha entrances that resemble progressive image loading.
- Keep the Android login composition aligned with the Figma mobile authorization reference recorded in `docs/product_decisions/mobile.md` and the Android logo aligned with web `ZLogoLanding`; this includes the curved-Z launcher asset. Golden screenshots must be reviewed against the Figma reference when the layout changes.
- All user-facing strings live in resources. Credentials, GitHub tokens, keystores, Telegram secrets, and generated local configuration stay out of Git.

## Authentication contracts

- Login offers Telegram (when configured with public client ID and Android redirect) and Password (`PasswordScreen` via `AuthAPI.Auth` with `log_pass`). Password sign-in and a login-page server address switcher (`ServerSettingsSheet` + `ServerConfigStore`) are shipped features across all build flavors for self-hosted servers (approved 2026-12-30). Legacy empty method responses still map to Telegram when a public bot ID is present. Never log out the user's Pixel Telegram session during testing; run test-account flows on emulator.
- The dormant password implementation calls `AuthAPI.Auth` with `log_pass`, trims only the username, and persists the returned session.
- Telegram login uses the official `org.telegram:login-sdk:1.0.0` with PKCE and a verified App Link, requests `profile` and `telegram:bot_access` to match web login, then calls `AuthAPI.Auth` with `telegram_oauth.id_token`. The Android App ID in the generated App URL is platform-specific and differs from the bot Client ID; dev and prod require separate native app registrations.
- The network layer attaches the raw access token in `authorization` metadata, with no `Bearer ` prefix.
- Refresh uses `AuthAPI.RefreshToken`; concurrent calls share one refresh. Unrecoverable refresh invalidates the session and returns to login with a visible reason.
- Session secrets use Android Keystore-backed encrypted DataStore and are excluded from backups. Never log credentials or tokens. Dev and prod sessions remain separate through their application sandboxes.
- `BuildConfig.BACKEND_USE_TLS` explicitly controls gRPC TLS. Dev may use cleartext only when its TLS override is false; prod always uses TLS and disallows cleartext traffic.
- Dev backend overrides use Gradle properties or environment variables. Prod backend endpoints are fixed; only its public Telegram redirect URI is configurable.
- Successful login opens Favorites Home. Logout lives in the bottom-bar user menu, calls the authenticated backend Logout when reachable, clears the local session regardless of network failure, and returns to Telegram sign-in.

## Playlist detail contracts

- Authenticated navigation uses `home`, `playlist/{playlistUuid}?trackId={trackId}`, `album/{playlistUuid}?trackId={trackId}`, `artist/{artistUuid}`, `my_albums`, `my_playlists`, `search`, `downloads`, and `settings`. Home is the root stack; second-layer routes unstack via scrubbable finger-linked left-to-right swipe-back (or downward swipe-back on playlist/album detail when the track list is at top; `InteractiveBackController.progress` + live warm previous-route preview underneath) or Back with the same close choreography — never by opening the sidebar. Sidebar uses a custom `HomeDrawerController` (no `ModalNavigationDrawer`): stationary drawer panel revealed behind Home as Home's content translates right 1:1 with finger (`homeDrawerGestures` on Home only, drag from ANY x on Home), closes on left-drag/scrim tap/Back with spring settle, and omits Search (Search lives on mobile bottom bar with auto-focused keyboard on entry and folds back into the search button with a genie transition). UUID is a string argument and optional track ID is a long `trackId` argument. Album cards on Home and album search results open album detail. Deep-link Back with an empty back stack falls back to Home.
- Playlist detail uses `PlaylistAPI.GetPlaylist`, 100-song `ListSongs` pages, complete liked-membership lookup, Follow/Unfollow, track like/unlike, track row playback, and track download. Metadata, initial songs, liked membership, and append errors remain independent; append retry keeps the same raw offset and de-duplicates by song ID.
- Save/like success invalidates Home through the session-scoped `PlaylistSessionState`. Logout and unrecoverable expiry clear shared state and remove the authenticated back stack.
- Playlist cards share `playlist-cover-{uuid}` into the detail hero over 300 ms. Shared artwork, session bottom chrome, and shimmer live in `core:designsystem`; do not add feature-to-feature imports.
- Full-app scope (approved 2026-12-30 in `docs/product_decisions/mobile.md`): album detail, playback, downloads, and search are now in scope and implemented. Full playlist/album playback & song management controls (Save, Shuffle, Download-all, Public/Private, Edit metadata, Share link, multi-select Add tracks, drag-reorder `ChangeSongsOrder`, track Edit via `UpdateSong`, Send to Telegram, Add/Remove) are in scope; per-track Download lives in row `⋮`. Artist page is implemented in `feature:artist` (`artist/{artistUuid}`, `GetArtistPage`, Like/Unlike, name edit when `canEdit`, Albums/Singles rows, playable Features), opened from Player artist tap, Search artist cards, and the sidebar Artists section. Add music / torrents lives in `feature:upload` (`AddTrackDialog` from sidebar footer `Create` button): audio upload + `CreateSong` metadata, `.torrent` upload, magnet link, tracker search, recent torrents and job pause/resume/delete/magnet. Comments thread remains omitted. Player has like/shuffle/repeat buttons and compact top handle spacing. `PlaybackController` in `core:data` is the shared Player boundary.

## Commands

For the fast development loop, run `make build` from `pkg/client/ZpotifyAndroid/`. It incrementally builds `devDebug`, installs `ru.zpotify.dev` on the connected device, and launches it without running tests or starting an emulator.

Run other commands from `pkg/client/ZpotifyAndroid/` unless noted otherwise. Use JDK 21 for the complete verification suite; see README for setup.

```bash
./gradlew :app:assembleDevDebug :app:assembleDevRelease :app:assembleProdRelease
./gradlew :core:network:generateDevDebugProto
./gradlew testDevDebugUnitTest
./gradlew :app:lintDevDebug detekt spotlessCheck
./gradlew verifyRoborazziDevDebug
./gradlew compareRoborazziDevDebug
./gradlew recordRoborazziDevDebug
./gradlew :feature:auth:assembleDevDebugAndroidTest
./gradlew :feature:playlist:assembleDevDebugAndroidTest
./gradlew connectedDevDebugAndroidTest
maestro test .maestro/
```

Shared tokens are generated from `pkg/client/design-tokens/`; run `npm run check --prefix pkg/client/design-tokens` from the repository root. Its package scripts and CI freshness check are authoritative.

## Verification boundaries

- Do not start the backend, Docker Compose, an emulator, or a second development service. Follow the root repository rules for live application checks.
- Use `make build` for routine interactive development: incremental build, USB install, and launch without test execution.
- Unit, screenshot, build, and lint checks run locally. Do not run device suites for every UI edit; use them for behavioral changes and milestone verification, or when the user asks.
- Prefer scoped `:feature:auth:connectedDevDebugAndroidTest` for login UI changes and `:feature:playlist:connectedDevDebugAndroidTest` for playlist changes. Run all-module `connectedDevDebugAndroidTest` only for cross-module changes or full milestone verification.
- Instrumented tests require one deliberately connected device. Avoid starting a local emulator for routine checks; CI owns the full emulator suite.
- Maestro targets `devDebug` / `ru.zpotify.dev` and may drive emulator/device UI with fake or explicitly configured development dependencies. Real Telegram login requires the user's BotFather setup; real password login requires a local test account. Export `testTagsAsResourceId` at the Compose root, use semantic IDs instead of coordinates, and hide the IME before tapping or asserting covered controls.
- Do not commit Maestro debug output, `local.properties`, credentials, or build outputs. Keep approved goldens under the corresponding feature `src/test/screenshots/` directory.

## Web-to-Android visual parity

Complete this loop for each migrated screen before handoff:

1. Capture the web reference at the target viewport and in every meaningful state: loading, content, empty, error, and interaction states used by that screen. Inspect the web implementation and computed styles; do not guess colors or dimensions.
2. Map those values to shared design tokens. Preserve web colors, typography, spacing, shapes, iconography, component ordering, and state behavior. Record any intentional mobile difference in `docs/product_decisions/mobile.md` before implementing it.
3. Run the relevant build, unit, Compose UI, detekt, Android Lint, and Roborazzi checks. Record and visually review every changed golden before running verification.
4. Install on the connected Pixel and run scoped device tests plus Maestro flows for the changed behavior. Exercise real calls where practical without starting another backend or emulator.
5. Capture device screenshots and a cold-start/interaction `screenrecord`. Extract frames with ffmpeg and inspect intermediate animation frames, not only the final state.
6. Compare web and Android side by side at the same state and viewport. Check colors, fonts, spacing, component shapes, icons, hierarchy, loading transitions, and animation timing. Continue until they match or an intentional difference is recorded.
7. Hand off only after every check passes and the comparison is complete. Include screenshot/video paths and any provider behavior that genuinely remains unverified. Do not ask the user to review intermediate work.

For Telegram App Links, never derive the App URL from the bot Client ID. Use the platform-specific Android App URL, require its public `assetlinks.json` to return the expected package and fingerprint, require `pm get-app-links` to report `verified`, and complete a real sign-in before accepting the flow.

See `README.md` for SDK/JDK setup, environment installation commands, GitHub Packages, BotFather/App Links, backend forwarding, golden screenshots, and manual real-login verification.
