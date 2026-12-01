#!/usr/bin/env bash
# Smoke test of the real server over HTTP: builds it, starts it on a temporary database with the demo seed, calls the
# main routes (read and write), checks the Jeju numbers, then stops it. Exit code 0 = pass.
#
# Environment: SMOKE_PORT (default 18080). Needs curl and python3.
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${SMOKE_PORT:-18080}"
BASE="http://127.0.0.1:${PORT}/api/v1"
DATA_DIR="$(mktemp -d)"
LOG="${DATA_DIR}/server.log"
SERVER_PID=""

cleanup() {
  if [[ -n "$SERVER_PID" ]] && kill -0 "$SERVER_PID" 2>/dev/null; then
    kill "$SERVER_PID" 2>/dev/null || true
    wait "$SERVER_PID" 2>/dev/null || true
  fi
  rm -rf "$DATA_DIR"
}
trap cleanup EXIT

fail() {
  echo "SMOKE FAILED: $*" >&2
  echo "--- server log (tail) ---" >&2
  tail -n 30 "$LOG" >&2 || true
  exit 1
}

echo "== build"
./gradlew -q :server:installDist

echo "== start (port $PORT, data $DATA_DIR)"
DATA_DIR="$DATA_DIR" PORT="$PORT" SEED=true BCRYPT_COST=4 server/build/install/server/bin/server >"$LOG" 2>&1 &
SERVER_PID=$!
for _ in $(seq 1 60); do
  if curl -fsS "$BASE/health" >/dev/null 2>&1; then break; fi
  kill -0 "$SERVER_PID" 2>/dev/null || fail "server exited during start"
  sleep 0.5
done
curl -fsS "$BASE/health" >/dev/null 2>&1 || fail "server did not answer /health within 30 s"

RESP=""
STATUS=""
# api METHOD PATH [JSON_BODY] [TOKEN] — sets RESP and STATUS.
api() {
  local method="$1" path="$2" body="${3:-}" token="${4:-}"
  local args=(-sS -X "$method" -o "$DATA_DIR/resp" -w '%{http_code}' "$BASE$path")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' --data "$body")
  STATUS="$(curl "${args[@]}")" || fail "curl $method $path"
  RESP="$(cat "$DATA_DIR/resp")"
}
# expect STATUS — checks the last status code.
expect() { [[ "$STATUS" == "$1" ]] || fail "expected HTTP $1, got $STATUS: $RESP"; }
# py EXPRESSION — evaluates a Python expression on the last JSON response bound to `d`, prints the result.
py() { python3 -c "import json,sys; d=json.loads(sys.stdin.read()); print($1)" <<<"$RESP"; }
check() { [[ "$(py "$1")" == "True" ]] || fail "check failed: $1 on $RESP"; }

echo "== health"
api GET /health; expect 200; check 'd["status"] == "ok"'

echo "== demo login and reads"
api POST /auth/login '{"email":"erwan@demo.splittrip","password":"demo-1234"}'; expect 200
TOKEN="$(py 'd["token"]')"
api GET /trips "" "$TOKEN"; expect 200; check 'len(d) == 3'
JEJU="$(py 'next(t["id"] for t in d if t["name"] == "Jeju weekend")')"
check 'next(t for t in d if t["name"] == "Jeju weekend")["myNetMinor"] == -40000'
api GET "/trips/$JEJU" "" "$TOKEN"; expect 200; check 'len(d["participants"]) == 3 and len(d["inviteCode"]) == 8'
api GET "/trips/$JEJU/expenses" "" "$TOKEN"; expect 200; check 'len(d) == 3'
api GET "/trips/$JEJU/balances" "" "$TOKEN"; expect 200
check 'sorted(b["netMinor"] for b in d["balances"]) == [-40000, -10000, 50000]'
api GET "/trips/$JEJU/settlement" "" "$TOKEN"; expect 200
check 'len(d["transfers"]) == 2 and d["naiveCount"] == 6 and d["savedCount"] == 4 and d["strategy"] == "OPTIMAL"'
api GET "/trips/$JEJU/summary" "" "$TOKEN"; expect 200; check 'd["totalMinor"] == 210000'
api GET "/trips/$JEJU/payments" "" "$TOKEN"; expect 200; check 'd == []'
api GET "/rates?base=KRW" "" "$TOKEN"; expect 200; check 'set(d["rates"]) == {"USD","EUR","JPY","GBP","CNY"}'

echo "== writes as a new account"
api POST /auth/register '{"email":"smoke@example.com","password":"smoke-pass-1","displayName":"Smoke"}'; expect 201
NEW="$(py 'd["token"]')"
api POST /trips '{"name":"Smoke trip","baseCurrency":"EUR","participantNames":["Friend"]}' "$NEW"; expect 201
TRIP="$(py 'd["id"]')"
ME="$(py 'd["participants"][0]["id"]')"
FRIEND="$(py 'd["participants"][1]["id"]')"
api POST "/trips/$TRIP/participants" '{"name":"Third"}' "$NEW"; expect 201
THIRD="$(py 'd["id"]')"
api PATCH "/trips/$TRIP/participants/$THIRD" '{"name":"Third person"}' "$NEW"; expect 200
api DELETE "/trips/$TRIP/participants/$THIRD" "" "$NEW"; expect 204
api POST "/trips/$TRIP/expenses" "{\"title\":\"Lunch\",\"category\":\"FOOD\",\"amountMinor\":2001,\"currency\":\"EUR\",\"paidByParticipantId\":\"$ME\",\"mode\":\"EQUAL\",\"splits\":[{\"participantId\":\"$ME\"},{\"participantId\":\"$FRIEND\"}],\"spentOn\":\"2026-12-01\"}" "$NEW"
expect 201
EXPENSE="$(py 'd["id"]')"
check 'sorted(s["shareMinor"] for s in d["splits"]) == [1000, 1001]'
api PUT "/trips/$TRIP/expenses/$EXPENSE" "{\"title\":\"Lunch\",\"category\":\"FOOD\",\"amountMinor\":3000,\"currency\":\"EUR\",\"paidByParticipantId\":\"$ME\",\"mode\":\"PERCENT\",\"splits\":[{\"participantId\":\"$ME\",\"value\":2500},{\"participantId\":\"$FRIEND\",\"value\":7500}],\"spentOn\":\"2026-12-01\"}" "$NEW"
expect 200
api GET "/trips/$TRIP/balances" "" "$NEW"; expect 200; check 'sorted(b["netMinor"] for b in d["balances"]) == [-2250, 2250]'
api POST "/trips/$TRIP/payments" "{\"fromParticipantId\":\"$FRIEND\",\"toParticipantId\":\"$ME\",\"amountMinor\":2250}" "$NEW"; expect 201
PAYMENT="$(py 'd["id"]')"
api GET "/trips/$TRIP/settlement" "" "$NEW"; expect 200; check 'd["transfers"] == []'
api DELETE "/trips/$TRIP/payments/$PAYMENT" "" "$NEW"; expect 204
api DELETE "/trips/$TRIP/expenses/$EXPENSE" "" "$NEW"; expect 204
api DELETE "/trips/$TRIP" "" "$NEW"; expect 204

echo "== authorization"
api GET /trips; expect 401
api GET "/trips/$JEJU" "" "$NEW"; expect 404

echo "SMOKE PASSED"
