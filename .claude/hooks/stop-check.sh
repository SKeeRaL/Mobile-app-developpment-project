#!/usr/bin/env bash
# Stop hook for autonomous SplitTrip runs.
# Only active when the runner sets SPLITTRIP_AUTONOMOUS=1 (so interactive sessions are never blocked).
# Exit 2 = "do not stop yet" (stderr is shown to Claude as the reason). Exit 0 = allow stop.
# Loop protection: at most MAX_BLOCKS blocks per session, then the stop is allowed and logged.
[ "${SPLITTRIP_AUTONOMOUS:-}" = "1" ] || exit 0

input=$(cat)
sid=$(printf '%s' "$input" | python3 -c '
import sys, json
try:
    print(json.load(sys.stdin).get("session_id", "x"))
except Exception:
    print("x")
' 2>/dev/null || echo x)

cd "${CLAUDE_PROJECT_DIR:-$(pwd)}" || exit 0
mkdir -p .claude/state logs/check

MAX_BLOCKS=3
cnt_file=".claude/state/stop-blocks-${sid}"
cnt=$(cat "$cnt_file" 2>/dev/null || echo 0)

if [ "$cnt" -ge "$MAX_BLOCKS" ]; then
  echo "- $(date '+%F %T') stop allowed after $MAX_BLOCKS blocks (failing check or uncommitted work; see logs/check/last.log)" \
    >> .claude/state/unclean-stops.log
  exit 0
fi

msg=""
if [ -x scripts/check.sh ] || [ -f scripts/check.sh ]; then
  if ! bash scripts/check.sh --quick > logs/check/last.log 2>&1; then
    msg="scripts/check.sh --quick is failing. Last lines:
$(tail -n 40 logs/check/last.log)

Fix the cause (never by weakening or deleting tests), re-run scripts/check.sh, commit, then finish."
  fi
fi

if [ -z "$msg" ] && [ -n "$(git status --porcelain 2>/dev/null)" ]; then
  msg="There are uncommitted changes. Commit them with a conventional message (or revert them if they are junk), make sure docs/PROGRESS.md is up to date and committed, then finish."
fi

if [ -n "$msg" ]; then
  echo $((cnt + 1)) > "$cnt_file"
  printf '%s\n' "$msg" >&2
  exit 2
fi

rm -f "$cnt_file"
exit 0
