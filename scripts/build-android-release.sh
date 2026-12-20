#!/usr/bin/env bash
set -euo pipefail
: "${MARKET_AI_KEYSTORE_PATH:?Set path to your private release keystore}"
: "${MARKET_AI_KEYSTORE_PASSWORD:?Set keystore password}"
: "${MARKET_AI_KEY_ALIAS:?Set key alias}"
: "${MARKET_AI_KEY_PASSWORD:?Set key password}"
cd "$(dirname "$0")/../android"
gradle --no-daemon :app:assembleRelease
APK="app/build/outputs/apk/release/app-release.apk"
if command -v apksigner >/dev/null 2>&1; then apksigner verify --verbose "$APK"; else echo "WARNING: apksigner unavailable; signature not verified" >&2; fi
echo "Release APK: $(cd "$(dirname "$APK")" && pwd)/$(basename "$APK")"
