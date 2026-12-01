#!/usr/bin/env bash
# Builds the demo APK (the `demo` build type: release code, not debuggable, signed with the SDK debug key, plain HTTP
# allowed to the demo server; DECISIONS D-056) and copies it to dist/SplitTrip-v1.apk.
#
#   scripts/build-apk.sh                                   app talks to http://10.0.2.2:8080/ (Android emulator)
#   scripts/build-apk.sh http://localhost:8080/            phone over USB after `adb reverse tcp:8080 tcp:8080`
#   scripts/build-apk.sh http://192.168.0.12:8080/         phone on the same Wi-Fi as the computer running the server
#
# The APK is signed with the Android SDK's debug key (no keystore in git). dist/ is git-ignored: hand the file in
# or attach it to a release. Install with: adb install -r dist/SplitTrip-v1.apk
set -euo pipefail
cd "$(dirname "$0")/.."

BASE_URL="${1:-}"
if [[ $# -gt 1 ]]; then
  echo "usage: scripts/build-apk.sh [api-base-url]" >&2
  exit 2
fi
if [[ -n "$BASE_URL" && ! "$BASE_URL" =~ ^https?://[^/]+/$ ]]; then
  echo "the base URL must look like http://host:port/ (with the trailing slash), got: $BASE_URL" >&2
  exit 2
fi

args=(--console=plain -q :app:assembleDemo)
[[ -n "$BASE_URL" ]] && args+=("-PapiBaseUrl=$BASE_URL")
./gradlew "${args[@]}"

mkdir -p dist
cp app/build/outputs/apk/demo/app-demo.apk dist/SplitTrip-v1.apk
echo "dist/SplitTrip-v1.apk ($(du -h dist/SplitTrip-v1.apk | cut -f1)) — API base URL: ${BASE_URL:-http://10.0.2.2:8080/ (emulator default)}"
