#!/usr/bin/env bash
set -euo pipefail

FLAVOR="${1:-dev}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

if [[ "$FLAVOR" != "dev" && "$FLAVOR" != "prod" ]]; then
  echo "Usage: $0 [dev|prod]" >&2
  exit 2
fi

ENV_FILE="${ZPOTIFY_APK_ENV_FILE:-$HOME/.config/zpotify/apk-garage.env}"
if [[ -f "$ENV_FILE" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "$ENV_FILE"
  set +a
fi

: "${AWS_ACCESS_KEY_ID:?Set AWS_ACCESS_KEY_ID (or in $ENV_FILE)}"
: "${AWS_SECRET_ACCESS_KEY:?Set AWS_SECRET_ACCESS_KEY (or in $ENV_FILE)}"
S3_ENDPOINT="${ZPOTIFY_GARAGE_S3_ENDPOINT:-${ZPOTIFY_DEV_UPLOAD_ENDPOINT:-http://151.243.171.161:3900}}"
PUBLIC_BASE="${ZPOTIFY_PUBLIC_BASE:-https://avbukov-claude.kontora-pidorasov.ru/apk/$FLAVOR}"
BUCKET="zpotify-android-$FLAVOR"
STABLE_APK_NAME="zpotify-$FLAVOR-latest.apk"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

VERSION_CODE="${ZPOTIFY_VERSION_CODE:-$(date +%s)}"
VERSION_NAME="${ZPOTIFY_VERSION_NAME:-0.1.0}"

cd "$PROJECT_DIR"
if [[ "$FLAVOR" == "dev" ]]; then
  ./gradlew --no-daemon --max-workers=2 :app:assembleDevDebug -Pzpotify.versionCode="$VERSION_CODE"
  APK_PATH="app/build/outputs/apk/dev/debug/app-dev-debug.apk"
else
  ./gradlew --no-daemon --max-workers=2 :app:assembleProdRelease -Pzpotify.versionCode="$VERSION_CODE"
  APK_PATH="app/build/outputs/apk/prod/release/app-prod-release.apk"
  if [[ ! -f "$APK_PATH" && -f "app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk" ]]; then
    echo "Refusing to upload unsigned prod APK. Configure release signingConfig first." >&2
    exit 1
  fi
fi

if command -v shasum >/dev/null 2>&1; then
  SHA256="$(shasum -a 256 "$APK_PATH" | awk '{print $1}')"
else
  SHA256="$(sha256sum "$APK_PATH" | awk '{print $1}')"
fi
if stat -f%z "$APK_PATH" >/dev/null 2>&1; then
  SIZE_BYTES="$(stat -f%z "$APK_PATH")"
else
  SIZE_BYTES="$(stat -c%s "$APK_PATH")"
fi
BUILT_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

MC_BIN="${MC_BIN:-$(command -v mc)}"
if [[ -z "$MC_BIN" ]]; then
  echo "mc (MinIO client) is required to upload to Garage S3" >&2
  exit 1
fi

MC_CONFIG_DIR="$(mktemp -d)"
trap 'rm -rf "$MC_CONFIG_DIR"' EXIT
export MC_CONFIG_DIR

ALIAS="zpotifygarage"
"$MC_BIN" alias set "$ALIAS" "$S3_ENDPOINT" "$AWS_ACCESS_KEY_ID" "$AWS_SECRET_ACCESS_KEY" --api S3v4 >/dev/null

echo "Uploading $APK_PATH -> $BUCKET ($FLAVOR, versionCode=$VERSION_CODE)"
"$MC_BIN" cp --attr "Content-Type=application/vnd.android.package-archive" \
  "$APK_PATH" "$ALIAS/$BUCKET/apks/zpotify-$FLAVOR-$VERSION_CODE.apk"
"$MC_BIN" cp --attr "Content-Type=application/vnd.android.package-archive" \
  "$APK_PATH" "$ALIAS/$BUCKET/$STABLE_APK_NAME"

MANIFEST_TMP="$(mktemp)"
cat >"$MANIFEST_TMP" <<EOF
{"versionCode":$VERSION_CODE,"versionName":"$VERSION_NAME","apkUrl":"$PUBLIC_BASE/$STABLE_APK_NAME","sha256":"$SHA256","sizeBytes":$SIZE_BYTES,"builtAt":"$BUILT_AT"}
EOF
"$MC_BIN" cp --attr "Content-Type=application/json,Cache-Control=no-store, max-age=0" \
  "$MANIFEST_TMP" "$ALIAS/$BUCKET/latest.json"
rm -f "$MANIFEST_TMP"

echo "Verifying public manifest replication..."
for attempt in 1 2 3 4 5 6; do
  BODY="$(curl -fsSL --max-time 15 "$PUBLIC_BASE/latest.json?verify=$VERSION_CODE" || true)"
  if [[ "$BODY" == *"\"versionCode\":$VERSION_CODE"* ]]; then
    APK_STATUS="$(curl -s -o /dev/null -w "%{http_code}" --max-time 15 -r 0-1023 "$PUBLIC_BASE/$STABLE_APK_NAME")"
    if [[ "$APK_STATUS" == "200" || "$APK_STATUS" == "206" ]]; then
      echo "Published and verified:"
      echo "  Manifest: $PUBLIC_BASE/latest.json"
      echo "  Download: $PUBLIC_BASE/$STABLE_APK_NAME"
      exit 0
    fi
  fi
  sleep 3
done

echo "Upload completed, but public URL verification timed out" >&2
exit 1
