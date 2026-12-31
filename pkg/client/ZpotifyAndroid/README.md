# Zpotify Android

Native Android client for authentication, Favorites Home, and playlist detail. It has a session-aware startup screen, Telegram sign-in, encrypted session restoration and refresh, and typed playlist destinations with ordered tracks, save/follow, and track likes. Password sign-in is disabled in the MVP method UI. Logout is available from the bottom-bar user menu. Album detail interactions and playback are not part of this milestone.

## Requirements

- Android Studio with SDK Platform 36 and Android SDK Build-Tools 36.0.0.
- JDK 21 for the complete build and verification suite; CI uses Temurin 21. The Android Studio JBR/JDK 25 can run Gradle builds, but detekt 1.23.8 itself supports only through JDK 22. On macOS with Homebrew:

  ```bash
  brew install openjdk@21
  export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
  export ANDROID_HOME="$HOME/Library/Android/sdk"
  ```
- GitHub credentials capable of reading the Telegram Login SDK package.
- For device checks: a Pixel or an API 35/36 emulator, `adb`, and Maestro.

Install SDK packages through Android Studio's SDK Manager or Google's Android CLI:

```bash
android sdk install "platforms;android-36"
android sdk install "build-tools;36.0.0"
```

minSdk is 26, and compile/target SDK is 36. Version catalog: `gradle/libs.versions.toml`.

## Environments and builds

The `environment` product flavor dimension has `dev` and `prod` flavors. Debug/release remains the build mode. The supported variants are `devDebug`, `devRelease`, and `prodRelease`; `prodDebug` is disabled.

| Flavor | Visible name | Application ID | Default backend |
| --- | --- | --- | --- |
| `dev` | `Zpotify Dev` | `ru.zpotify.dev` | `zpotify.ru:443`, TLS |
| `prod` | `Zpotify` | `ru.zpotify` | `zpotify.ru:443`, TLS |

The application IDs give dev and prod separate Android sandboxes, including encrypted session DataStore and Telegram client-ID preferences. Install both without uninstalling either to keep their sessions separate.

Run commands from `pkg/client/ZpotifyAndroid/`:

```bash
./gradlew :app:assembleDevDebug
./gradlew :app:assembleDevRelease
./gradlew :app:assembleProdRelease
```

`core:network` generates Java-lite messages, gRPC-Java, and gRPC-Kotlin clients directly from the auth, user, and playlist service protos and their imports. Include roots point at the monorepo's locked `proto_modules`; no proto copies live in Android. Generated output stays under `core/network/build/` and must not be edited.

To regenerate explicitly after a generated service proto or locked import changes:

```bash
./gradlew :core:network:generateDevDebugProto
```

Shared brand colors, spacing, typography, shapes, and motion come from `pkg/client/design-tokens/`. Check generated outputs from the repository root:

```bash
npm run check --prefix pkg/client/design-tokens
```

Comfortaa is bundled locally under the SIL Open Font License. The font is in `core/designsystem/src/main/res/font/`, and its license is in `core/designsystem/src/main/assets/Comfortaa-OFL.txt`.

## Environment configuration

Checked-in `config/dev.properties` and `config/prod.properties` contain only non-secret defaults. Dev overrides resolve in this order: flavor-specific Gradle property, existing generic Gradle property, flavor-specific environment variable, generic environment variable, checked-in default. Put local values in the project or user-level Gradle properties, or pass them with `-P`; do not commit credentials or Telegram secrets.

| Setting | Generic dev Gradle property | Generic environment variable | Dev default |
| --- | --- | --- | --- |
| Backend host | `zpotify.backend.host` | `ZPOTIFY_BACKEND_HOST` | `zpotify.ru` |
| Backend port | `zpotify.backend.port` | `ZPOTIFY_BACKEND_PORT` | `443` |
| Backend TLS | `zpotify.backend.use.tls` | `ZPOTIFY_BACKEND_USE_TLS` | `true` |
| Telegram redirect URI | `zpotify.telegram.redirect.uri` | `ZPOTIFY_TELEGRAM_REDIRECT_URI` | `https://app2163091791-login.tg.dev/tglogin` |
| GitHub Packages user | `gpr.user` | `GITHUB_USERNAME` | none |
| GitHub Packages token | `gpr.key` | `GITHUB_TOKEN` | none |

Dev also accepts `zpotify.dev.backend.host`, `zpotify.dev.backend.port`, `zpotify.dev.backend.use.tls`, and `zpotify.dev.telegram.redirect.uri`, with corresponding `ZPOTIFY_DEV_BACKEND_HOST`, `ZPOTIFY_DEV_BACKEND_PORT`, `ZPOTIFY_DEV_BACKEND_USE_TLS`, and `ZPOTIFY_DEV_TELEGRAM_REDIRECT_URI` variables. These flavor-specific values take precedence over generic values.

Prod ignores all backend host, port, and TLS overrides. Its public Telegram redirect can be set independently with `zpotify.prod.telegram.redirect.uri` or `ZPOTIFY_PROD_TELEGRAM_REDIRECT_URI`; the generic redirect property/variable also applies when no flavor-specific value is present. This permits different dev and prod redirects in one Gradle invocation. Do not put a Telegram bot token, client secret, or other Telegram secret in Android. Each backend returns its public client ID at runtime through `GetAuthMethods`.

`BuildConfig.BACKEND_USE_TLS`, rather than `BuildConfig.DEBUG`, controls gRPC transport security. Setting dev TLS to `false` also permits cleartext in that dev variant's manifest. Prod always sets TLS to true and cleartext traffic to false.

The Telegram SDK is published as `org.telegram:login-sdk:1.0.0` in `TelegramMessenger/telegram-login-android` GitHub Packages. A GitHub personal access token needs `read:packages`.

## Install and run

For the normal fast development loop, run this from `pkg/client/ZpotifyAndroid/`:

```bash
make build
```

It incrementally builds `devDebug`, installs it on the connected USB device as `ru.zpotify.dev`, and launches **Zpotify Dev**. It does not run unit, instrumented, or Maestro tests and does not start an emulator. The phone must appear as `device` in `adb devices`; accept its USB-debugging authorization prompt if necessary.

The commands below require a deliberately started emulator or connected device and an already-running backend where applicable.

### Default hosted dev

Uses `https://zpotify.ru:443`:

```bash
./gradlew :app:installDevDebug
adb shell am start -n ru.zpotify.dev/ru.zpotify.MainActivity
```

### Local backend on an emulator

An emulator reaches a backend on the host through `10.0.2.2`:

```bash
./gradlew \
  -Pzpotify.backend.host=10.0.2.2 \
  -Pzpotify.backend.port=8087 \
  -Pzpotify.backend.use.tls=false \
  :app:installDevDebug
adb shell am start -n ru.zpotify.dev/ru.zpotify.MainActivity
```

### Local backend on a Pixel with adb reverse

```bash
adb reverse tcp:8087 tcp:8087
ZPOTIFY_BACKEND_HOST=127.0.0.1 \
ZPOTIFY_BACKEND_PORT=8087 \
ZPOTIFY_BACKEND_USE_TLS=false \
make build
```

### Custom dev backend

For a TLS backend on `dev-backend.example.com:8443`:

```bash
ZPOTIFY_BACKEND_HOST=dev-backend.example.com \
ZPOTIFY_BACKEND_PORT=8443 \
ZPOTIFY_BACKEND_USE_TLS=true \
make build
```

Gradle properties can be used instead:

```bash
./gradlew \
  -Pzpotify.backend.host=dev-backend.example.com \
  -Pzpotify.backend.port=8443 \
  -Pzpotify.backend.use.tls=true \
  :app:installDevDebug
```

### Production release

```bash
./gradlew :app:assembleProdRelease
```

The default project has no release keystore configured, so this writes `app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk`. Sign it with the production release signing process before installing it as `ru.zpotify`.

## Telegram, BotFather, and verified App Links

1. In BotFather, open **Bot Settings > Login Widget** and register the applicable Android package: `ru.zpotify.dev` for dev or `ru.zpotify` for prod.
2. Register every applicable signing certificate SHA-256 fingerprint, including local debug and release fingerprints. Obtain them with `./gradlew :app:signingReport`.
3. Use the generated redirect URI `https://app{appid}-login.tg.dev/tglogin`, replacing `{appid}` with the Android native app registration ID shown in that platform entry's **App URL**. This ID is different from the bot Client ID returned by `GetAuthMethods`. Set the dev or prod redirect property/environment variable described above. Do not substitute a custom scheme or a WebView callback.
4. Ensure the environment's backend `GetAuthMethods` response enables `AuthMethod_Telegram` and supplies the matching non-secret `telegram_bot_id`. Android reads the client ID at runtime; it is not hard-coded.
5. Reinstall after changing the redirect host. Check App Link verification with `adb shell pm get-app-links ru.zpotify.dev` or `adb shell pm get-app-links ru.zpotify`. Dev and prod require separate native app entries and Android App URLs because their package names and signing fingerprints differ; never reuse the dev App URL for prod.

The manifest uses `android:autoVerify="true"` for the configured variant-specific HTTPS host and exact `/tglogin` path. The adapter rejects unrelated actions, origins, ports, fragments, and paths before calling the official SDK. The SDK owns the S256 PKCE verifier/challenge and code exchange. It requests `profile` and `telegram:bot_access`, matching the web login's profile and bot-message access. Its returned `id_token` is sent to `AuthAPI.Auth` as `telegram_oauth.id_token`; the backend remains responsible for token verification. With a blank or invalid redirect URI, Telegram stays disabled with a visible unconfigured message and no authentication controls.

## Verification

```bash
./gradlew :app:assembleDevDebug :app:assembleDevRelease :app:assembleProdRelease
./gradlew testDevDebugUnitTest
./gradlew spotlessCheck detekt :app:lintDevDebug
./gradlew verifyRoborazziDevDebug
./gradlew :feature:auth:assembleDevDebugAndroidTest
./gradlew :feature:playlist:assembleDevDebugAndroidTest
```

These checks need no live backend and do not depend on developer-specific backend overrides. JVM tests cover generated environment/TLS wiring, session restoration, access/refresh expiry, single-flight concurrent refresh, rejection and transient failures, validation, retained form values, duplicate submissions, Telegram cancellation, and error mapping. Instrumented Compose tests cover fields, IME Done, visibility, loading/disabled states, errors, and forward/back navigation.

Run instrumented tests only with one deliberately connected device. For login UI work, prefer the scoped feature suite:

```bash
./gradlew :feature:auth:connectedDevDebugAndroidTest
```

Use all-module `connectedDevDebugAndroidTest` for cross-module changes or full milestone verification; CI runs the complete emulator suite.

Roborazzi goldens are committed under `feature/auth/src/test/screenshots/`. To review or intentionally update them:

```bash
./gradlew compareRoborazziDevDebug
./gradlew recordRoborazziDevDebug
./gradlew verifyRoborazziDevDebug
```

Review every changed image before keeping it. Reports and comparison images under `build/` are ignored.

Maestro targets `devDebug` / `ru.zpotify.dev`, contains no credentials, and checks that Telegram is visible while password sign-in is absent:

```bash
./gradlew :app:installDevDebug
maestro test .maestro/
```

Maestro device output stays outside Git. Real provider checks require the configuration below.

## Manual real-login checks

Use the already-running development service.

### Telegram

1. Complete BotFather package, signing SHA-256, backend client ID, and verified App Link setup. Confirm `adb shell pm get-app-links ru.zpotify.dev` reports the expected verified domain.
2. Tap Continue with Telegram. Approve in Telegram or the SDK's external authentication agent. The backend verifies the returned ID token, Android persists the Zpotify session, and the success destination appears.
3. Cancel provider authorization. A cancellation message appears and no Zpotify session is created. Retry succeeds when approved.
4. Build once without the redirect URI. Telegram and password controls stay hidden, and a configuration snackbar explains why.
5. Open an unrelated HTTPS callback or a URL with the wrong host/path. It must be ignored and must not invoke the SDK.

### Motion and navigation

1. Repeat startup with system animator/transition scale set to zero. Navigation and interactions remain usable without decorative movement.
2. Inspect the vector orbital entrance, method loading brand, button-to-progress transition, disabled/pressed states, inline error appearance, and success entrance at normal font size and increased system font size.

Use Logout in the Favorites user menu to revoke the reachable server session, clear the local session, and return to Telegram sign-in. Local sign-out also completes when the network is unavailable.

## Favorites Home

Favorites loads liked albums, liked songs, and saved playlists. User metadata and liked songs use UserAPI.Me and PlaylistAPI.ListSongs; the library uses PlaylistAPI.ListPlaylists, and removing a liked song uses DeleteSong. Remote artwork uses Coil Compose and its OkHttp network integration.

Home screenshot fixtures and instrumented tests live in `feature/home/src/test/` and `feature/home/src/androidTest/`. Build the device test APK with `./gradlew :feature:home:assembleDevDebugAndroidTest`; run `./gradlew :feature:home:connectedDevDebugAndroidTest` only on a deliberately selected device. Record and inspect Home goldens before `./gradlew verifyRoborazziDevDebug`.

The credential-free debug-only Favorites fixture is entered through the `home_fixture=favorites` launch argument; it holds sample data in memory and never creates or modifies a session. `home_fixture_state=content|loading|empty|error|unlike_rollback` selects deterministic Home states without hosted authentication or a backend. The rollback scenario exposes a debug-only `Simulate unlike failure` control after optimistic removal so device flows can complete the failure deterministically. Fixture source is excluded from release builds, whose fixture entry point always declines the override. With a deliberately connected device, run `maestro test .maestro/favorites.yaml`; the flow covers content, loading, empty, error/retry, unlike success and rollback, song callbacks, and the user menu. This fixture does not test the real backend or real logout.

## Playlist detail

`feature:playlist` implements the typed `playlist/{playlistUuid}?track={trackId}` destination. Home playlist cards open that route; album cards remain inactive. The `album/{playlistUuid}?track={trackId}` route exists only to canonicalize an artist-bearing collection opened through the playlist route and preserves the optional track ID. System Back and recreation restore the authenticated back stack and Home's existing scroll position. Logout and unrecoverable expiry clear that stack and all session-scoped invalidation state.

Metadata and 100-song pages load independently. Append failures retain loaded rows and retry the same raw offset. Follow/Unfollow and track likes expose pending, duplicate suppression, optimistic rollback, and visible errors. Hearts remain disabled until complete liked-membership is known. Save success and track-like success invalidate the corresponding Home section through `PlaylistSessionState`. `PlaylistPlayerSelection` carries the source ID, ordered loaded tracks, selected entry/index, remaining-page flag, and collection-cover fallback for the later Player milestone; no playback UI exists.

Playlist goldens live in `feature/playlist/src/test/screenshots/`. Build the device test APK with `./gradlew :feature:playlist:assembleDevDebugAndroidTest`, then record and inspect images before `./gradlew verifyRoborazziDevDebug`.

The credential-free debug-only playlist fixture is selected with `playlist_fixture=content|loading|empty|not_found|pagination_error|save_rollback|like_rollback|deep_link|recreate`. It drives the real authenticated navigation with in-memory data and never creates or modifies a session. Save/like rollback scenarios expose deterministic completion controls while their fake mutation is pending; `recreate` exposes an actual activity-recreation control. Release fixture code always declines the override. With a deliberately connected device, run `maestro test .maestro/playlist.yaml`; the flow covers Home→detail→Back, pagination/retry, save/like success and rollback, empty/not-found/loading, deep link, and recreation. It does not test the real backend or real logout.


## Dev APK publishing and in-app updates

Built APKs are stored in Garage S3 (replicated across `de`, `nl`, and `rf` nodes) in separate buckets: `zpotify-android-dev` and `zpotify-android-prod`. Primary public HTTPS download URLs are proxied by Caddy on NL at `https://avbukov-claude.kontora-pidorasov.ru/apk/dev/` and `https://avbukov-claude.kontora-pidorasov.ru/apk/prod/` (for example `https://avbukov-claude.kontora-pidorasov.ru/apk/dev/zpotify-dev-latest.apk`) with `Content-Disposition: attachment`.

Use this separate origin rather than `zpotify.ru` for browser download links: `zpotify.ru` is a PWA whose existing Workbox service worker (`NavigationRoute` without a denylist) intercepts browser navigations and returns the SPA `index.html`. `vite.config.ts` now denylist's `/apk/`, `/api`, `/wapi`, and `/zpotify_api.` for future web builds, and `https://zpotify.ru/apk/dev/...` also proxies to Garage on `sc` for non-browser clients.

To build `devDebug` (signed with the local debug keystore, same signature as `make build` USB installs), upload to the dev bucket, and verify the public manifest:

```bash
./scripts/publish-apk.sh dev   # or prod for assembleProdRelease -> zpotify-android-prod
```

Uploader credentials and endpoint overrides are read from env or `~/.config/zpotify/apk-garage.env` (outside git, chmod 600):

```properties
AWS_ACCESS_KEY_ID=...
AWS_SECRET_ACCESS_KEY=...
ZPOTIFY_GARAGE_S3_ENDPOINT=http://151.243.171.161:3900
```

In dev builds only, the bottom-bar avatar menu contains **Download and install update**. It downloads with Telegram-style progress (dialog bar + avatar progress ring, cancel supported), verifies SHA-256, and opens the Android system installer. The first install from this source requires granting "Install unknown apps" permission in Settings; returning to the app resumes installation automatically. Dev icons carry a small amber bug badge in the bottom-right corner; prod icons and manifests do not have the dev updater badge or enabled menu item.
