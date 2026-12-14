#!/usr/bin/env bash
# One command for a demo on a Mac: the server with the demo data, the Android emulator, the app installed and opened.
#
#   scripts/mac-demo.sh            keep the data in ./data (demo data is created only if it is empty)
#   scripts/mac-demo.sh --reset    start again from fresh demo data
#
# Noah's demo account gets the password in NOAH_PASSWORD (default test1234; the server requires 8 characters or more).
# Other settings: AVD (emulator name, default: the first one Android Studio created), PORT (default 8080).
# Ctrl+C stops the server; the emulator stays open.
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${PORT:-8080}"
API="http://localhost:${PORT}/api/v1"
NOAH_EMAIL="noah@demo.splittrip"
NOAH_PASSWORD="${NOAH_PASSWORD:-test1234}"
SDK="$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)"
SDK="${SDK:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
EMULATOR="$SDK/emulator/emulator"
ADB="$SDK/platform-tools/adb"
mkdir -p logs

if [[ "${#NOAH_PASSWORD}" -lt 8 ]]; then
  echo "NOAH_PASSWORD must have at least 8 characters (server rule)." >&2
  exit 2
fi

# ---- 1. Server -------------------------------------------------------------------------------------------------
SERVER_PID=""
if curl -sf "$API/health" >/dev/null 2>&1; then
  echo "Server already running on port $PORT."
else
  if [[ "${1:-}" == "--reset" ]]; then
    rm -f data/splittrip.db data/splittrip.db-wal data/splittrip.db-shm
    echo "Demo database removed: fresh demo data."
  fi
  echo "Starting the server (log: logs/server.log)…"
  SEED=true PORT="$PORT" ./gradlew --console=plain -q :server:run >logs/server.log 2>&1 &
  SERVER_PID=$!
  trap '[[ -n "$SERVER_PID" ]] && kill "$SERVER_PID" 2>/dev/null; echo; echo "Server stopped."' EXIT
  for _ in $(seq 1 120); do
    curl -sf "$API/health" >/dev/null 2>&1 && break
    kill -0 "$SERVER_PID" 2>/dev/null || { echo "The server did not start, see logs/server.log" >&2; exit 1; }
    sleep 1
  done
  curl -sf "$API/health" >/dev/null || { echo "The server did not answer in 2 minutes, see logs/server.log" >&2; exit 1; }
fi

# ---- 2. Noah's password (only while it is still the seed's demo-1234) -----------------------------------------------
login() {
  curl -sf -X POST "$API/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$NOAH_EMAIL\",\"password\":\"$1\"}" 2>/dev/null \
    | python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])' 2>/dev/null || true
}
if [[ -z "$(login "$NOAH_PASSWORD")" ]]; then
  TOKEN="$(login demo-1234)"
  if [[ -n "$TOKEN" ]]; then
    curl -sf -X POST "$API/me/password" -H 'Content-Type: application/json' -H "Authorization: Bearer $TOKEN" \
      -d "{\"currentPassword\":\"demo-1234\",\"newPassword\":\"$NOAH_PASSWORD\"}" >/dev/null \
      && echo "Password of $NOAH_EMAIL set." || echo "Could not set the password of $NOAH_EMAIL." >&2
  fi
fi

# ---- 3. Emulator ---------------------------------------------------------------------------------------------------
if "$ADB" devices | grep -q $'^emulator-[0-9]*\tdevice$'; then
  echo "Emulator already running."
else
  AVD="${AVD:-$("$EMULATOR" -list-avds | head -n 1)}"
  [[ -n "$AVD" ]] || { echo "No emulator found: create one in Android Studio (Device Manager)." >&2; exit 1; }
  echo "Starting the emulator $AVD (log: logs/emulator.log)…"
  nohup "$EMULATOR" -avd "$AVD" >logs/emulator.log 2>&1 &
fi
"$ADB" wait-for-device
until [[ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; do sleep 2; done

# ---- 4. App ----------------------------------------------------------------------------------------------------------
echo "Installing the app…"
./gradlew --console=plain -q :app:installDebug
"$ADB" shell am start -n com.splittrip.app/.MainActivity >/dev/null

cat <<INFO

SplitTrip is open on the emulator.
  Your account: $NOAH_EMAIL / $NOAH_PASSWORD
  Others:       erwan@demo.splittrip, rijun@demo.splittrip / demo-1234
INFO

if [[ -n "$SERVER_PID" ]]; then
  echo "Server running. Ctrl+C to stop it."
  wait "$SERVER_PID"
fi
