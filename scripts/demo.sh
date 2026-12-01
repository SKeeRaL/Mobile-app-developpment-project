#!/usr/bin/env bash
# Starts the SplitTrip server with the demo data of SPEC 10 and prints how to reach it.
#
#   scripts/demo.sh            start (seeds ./data only if it has no account yet)
#   scripts/demo.sh --reset    delete the demo database in ./data first, then start with fresh demo data
#
# Environment: PORT (default 8080). Data lives in ./data (git-ignored). Stop with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${PORT:-8080}"

if [[ "${1:-}" == "--reset" ]]; then
  rm -f data/splittrip.db data/splittrip.db-wal data/splittrip.db-shm
  echo "Demo database removed; fresh demo data will be created."
elif [[ -n "${1:-}" ]]; then
  echo "usage: scripts/demo.sh [--reset]" >&2
  exit 2
fi

LAN_IP="$(hostname -I 2>/dev/null | awk '{print $1}')"

cat <<EOF
SplitTrip demo server
  Local:            http://localhost:${PORT}/api/v1/health
  Android emulator: http://10.0.2.2:${PORT}/   (the app's default base URL)
  Phone over USB:   adb reverse tcp:${PORT} tcp:${PORT}  then  http://localhost:${PORT}/
  Phone on Wi-Fi:   http://${LAN_IP:-<this-computer-ip>}:${PORT}/   (build the app with -PapiBaseUrl=...)

Demo accounts (password: demo-1234)
  erwan@demo.splittrip   Erwan
  noah@demo.splittrip    Noah
  rijun@demo.splittrip   리쥔이

Trips: "Jeju weekend" (KRW, 3 people), "Paris in spring" (EUR, 4), "Busan MT" (KRW, 5).
Starting… (Ctrl+C to stop)
EOF

exec env SEED=true PORT="$PORT" ./gradlew --console=plain -q :server:run
