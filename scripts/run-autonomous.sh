#!/usr/bin/env bash
# SplitTrip autonomous build runner.
#
# Starts fresh headless Claude Code sessions in a loop until docs/PROGRESS.md says STATUS: DONE (or BLOCKED),
# the deadline passes, or the session budget is used up. All progress lives in git + docs/PROGRESS.md, so you can
# stop it any time (Ctrl+C) and run it again: it resumes where the repository says it is.
#
# Usage: scripts/run-autonomous.sh [options]
#   --deadline "YYYY-MM-DD HH:MM"  local time; no new session starts after it (the prompt also tells Claude)
#   --max-sessions N               default 14
#   --model NAME                   e.g. opus, sonnet (default: your Claude Code default)
#   --budget-usd X                 per-session cap (API-billed accounts only; client-side estimate)
#   --allow-push                   let Claude run exactly `git push origin claude/v1` (never main, never force)
#   --no-review                    skip the final review session
#   --skip-doctor                  skip the environment check
#   --once                         run a single session then stop
#   --dry-run                      print what would run, change nothing
# Env overrides: MAX_TURNS (400) MAX_FAILS (5) SLEEP_ON_FAIL seconds (1800)
set -u -o pipefail

SCRIPT="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$SCRIPT")/.." || exit 1
ROOT=$PWD

# Keep the machine awake while running (a sleeping laptop kills the run).
if [ -z "${SPLITTRIP_AWAKE:-}" ]; then
  export SPLITTRIP_AWAKE=1
  # Only use an inhibitor that provably works here (systemd-inhibit can exist yet fail without a session bus).
  if command -v systemd-inhibit >/dev/null 2>&1 \
     && systemd-inhibit --what=sleep:idle --who=splittrip --why="probe" true >/dev/null 2>&1; then
    exec systemd-inhibit --what=sleep:idle --who=splittrip --why="autonomous build" bash "$SCRIPT" "$@"
  elif command -v caffeinate >/dev/null 2>&1 && caffeinate -i true >/dev/null 2>&1; then
    exec caffeinate -i bash "$SCRIPT" "$@"
  fi
fi

MAX_SESSIONS=${MAX_SESSIONS:-14}
MAX_TURNS=${MAX_TURNS:-400}
MAX_FAILS=${MAX_FAILS:-5}
SLEEP_ON_FAIL=${SLEEP_ON_FAIL:-1800}
MODEL=${MODEL:-}
BUDGET_USD=${BUDGET_USD:-}
DEADLINE=""
ALLOW_PUSH=0
REVIEW=1
SKIP_DOCTOR=0
ONCE=0
DRY=0
BRANCH="claude/v1"

usage() { sed -n '2,19p' "$SCRIPT" | sed 's/^# \{0,1\}//'; }

while [ $# -gt 0 ]; do
  case "$1" in
    --deadline) DEADLINE=${2:-}; shift 2;;
    --max-sessions) MAX_SESSIONS=${2:-}; shift 2;;
    --model) MODEL=${2:-}; shift 2;;
    --budget-usd) BUDGET_USD=${2:-}; shift 2;;
    --allow-push) ALLOW_PUSH=1; shift;;
    --no-review) REVIEW=0; shift;;
    --skip-doctor) SKIP_DOCTOR=1; shift;;
    --once) ONCE=1; shift;;
    --dry-run) DRY=1; shift;;
    -h|--help) usage; exit 0;;
    *) echo "unknown option: $1" >&2; usage; exit 2;;
  esac
done

LOGDIR="$ROOT/logs/autonomous"
mkdir -p "$LOGDIR" "$ROOT/.claude/state"
log() { printf '%s  %s\n' "$(date '+%F %T')" "$*" | tee -a "$LOGDIR/run.log"; }

status() { grep -m1 '^STATUS:' docs/PROGRESS.md 2>/dev/null | sed 's/^STATUS:[[:space:]]*//' | tr -d '\r[:space:]'; }
fingerprint() { printf '%s %s' "$(git rev-parse HEAD 2>/dev/null)" "$(git hash-object docs/PROGRESS.md 2>/dev/null)"; }
to_epoch() { python3 -c 'import sys,datetime;print(int(datetime.datetime.strptime(sys.argv[1],"%Y-%m-%d %H:%M").timestamp()))' "$1" 2>/dev/null; }
summarize() {
  python3 - "$1" <<'PY'
import json, sys
try:
    d = json.load(open(sys.argv[1]))
    r = (d.get("result") or "").strip().replace("\n", " ")
    print(f"turns={d.get('num_turns','?')} cost=${d.get('total_cost_usd','?')} is_error={d.get('is_error')} | {r[:260]}")
except Exception as e:
    print(f"(no parsable output: {e})")
PY
}

# ---------------------------------------------------------------- preflight
command -v claude >/dev/null 2>&1 || { echo "claude CLI not found in PATH"; exit 1; }
command -v python3 >/dev/null 2>&1 || { echo "python3 not found"; exit 1; }
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || { echo "not inside a git repository"; exit 1; }
if [ -z "$(git config user.name)" ] || [ -z "$(git config user.email)" ]; then
  echo "git user.name / user.email are not set: commits would fail. Set them first."; exit 1
fi

DEADLINE_EPOCH=""
if [ -n "$DEADLINE" ]; then
  DEADLINE_EPOCH=$(to_epoch "$DEADLINE")
  [ -n "$DEADLINE_EPOCH" ] || { echo "bad --deadline, expected \"YYYY-MM-DD HH:MM\""; exit 2; }
fi

if [ "$DRY" = 1 ]; then
  echo "[dry-run] root=$ROOT branch=$BRANCH max_sessions=$MAX_SESSIONS max_turns=$MAX_TURNS model=${MODEL:-default}"
  echo "[dry-run] deadline=${DEADLINE:-none} allow_push=$ALLOW_PUSH review=$REVIEW status=$(status)"
  echo "[dry-run] session command:"
  echo "  SPLITTRIP_AUTONOMOUS=1 claude -p \"<prompts/session.md + footer>\" --permission-mode dontAsk --max-turns $MAX_TURNS --output-format json${MODEL:+ --model $MODEL}${BUDGET_USD:+ --max-budget-usd $BUDGET_USD}$([ "$ALLOW_PUSH" = 1 ] && echo " --allowedTools \"Bash(git push origin $BRANCH)\"")"
  exit 0
fi

if [ "$SKIP_DOCTOR" = 0 ]; then
  bash scripts/doctor.sh || { echo; echo "Environment check failed. Fix the [!!] lines above (or use --skip-doctor at your own risk)."; exit 1; }
fi

if git show-ref --verify --quiet "refs/heads/$BRANCH"; then
  git switch "$BRANCH" >/dev/null 2>&1 || { echo "cannot switch to $BRANCH (uncommitted changes in the way?)"; exit 1; }
else
  git switch -c "$BRANCH" >/dev/null 2>&1 || { echo "cannot create $BRANCH"; exit 1; }
fi
[ "$(git rev-parse --abbrev-ref HEAD)" = "$BRANCH" ] || { echo "not on $BRANCH"; exit 1; }

if ! git ls-files --error-unmatch CLAUDE.md >/dev/null 2>&1; then
  log "committing the build kit on $BRANCH"
  for p in CLAUDE.md .gitignore .claude docs scripts prompts dist LAUNCH_GUIDE.fr.md; do
    [ -e "$p" ] && git add "$p"
  done
  git commit -q -m "chore: add autonomous build kit (spec, plan, design, guardrails)" || { echo "kit commit failed"; exit 1; }
fi

if [ -n "$DEADLINE_EPOCH" ]; then
  printf '%s (local time, epoch %s)\n' "$DEADLINE" "$DEADLINE_EPOCH" > .claude/state/deadline
else
  rm -f .claude/state/deadline
fi

log "runner start: branch=$BRANCH status=$(status) max_sessions=$MAX_SESSIONS deadline=${DEADLINE:-none} model=${MODEL:-default}"
trap 'log "interrupted (Ctrl+C). Run the script again to resume."; exit 130' INT TERM

run_claude() { # $1 = prompt file, $2 = label
  local ts out err prompt rc
  ts=$(date +%Y%m%d-%H%M%S)
  out="$LOGDIR/$ts-$2.json"; err="$LOGDIR/$ts-$2.err"
  prompt="$(cat "$1")

---
Runner context: $2. Local time now: $(date '+%F %T %Z'). Deadline: ${DEADLINE:-none}. Branch: $BRANCH."
  local cmd=(claude -p "$prompt" --permission-mode dontAsk --max-turns "$MAX_TURNS" --output-format json)
  [ -n "$MODEL" ] && cmd+=(--model "$MODEL")
  [ -n "$BUDGET_USD" ] && cmd+=(--max-budget-usd "$BUDGET_USD")
  [ "$ALLOW_PUSH" = 1 ] && cmd+=(--allowedTools "Bash(git push origin $BRANCH)")
  SPLITTRIP_AUTONOMOUS=1 "${cmd[@]}" >"$out" 2>"$err"
  rc=$?
  log "$2 finished rc=$rc $(summarize "$out")"
  [ -s "$err" ] && log "$2 stderr (last line): $(tail -n 1 "$err")"
  if grep -qs 'has not been trusted' "$err" "$out"; then
    log "Claude Code ignored the project's permissions because this folder is not trusted."
    log "Run 'claude' once in $ROOT, accept the trust dialog, exit, then rerun this script."
    exit 1
  fi
  return $rc
}

# ---------------------------------------------------------------- main loop
fails=0
i=0
while [ "$i" -lt "$MAX_SESSIONS" ]; do
  case "$(status)" in
    DONE) log "STATUS: DONE"; break;;
    BLOCKED) log "STATUS: BLOCKED — read docs/PROGRESS.md (Blockers)"; exit 3;;
  esac
  if [ -n "$DEADLINE_EPOCH" ] && [ "$(date +%s)" -ge "$DEADLINE_EPOCH" ]; then
    log "deadline reached; stopping before starting a new session"; break
  fi
  i=$((i + 1))
  before=$(fingerprint)
  log "session $i/$MAX_SESSIONS starting (status=$(status))"
  run_claude prompts/session.md "s$i"; rc=$?
  after=$(fingerprint)

  if [ "$rc" -ne 0 ] || [ "$before" = "$after" ]; then
    fails=$((fails + 1))
    log "no progress or error (rc=$rc), consecutive failures: $fails/$MAX_FAILS"
    if [ "$i" -eq 1 ] && [ "$before" = "$after" ]; then
      log "the very first session made no progress: check $LOGDIR (login? permissions? usage limit?) then rerun"; exit 1
    fi
    [ "$fails" -ge "$MAX_FAILS" ] && { log "too many failures in a row, stopping"; exit 1; }
    log "sleeping ${SLEEP_ON_FAIL}s (usage limits usually reset within hours)"
    sleep "$SLEEP_ON_FAIL"
  else
    fails=0
  fi
  [ "$ONCE" = 1 ] && break
done

# ---------------------------------------------------------------- final review
if [ "$(status)" = "DONE" ] && [ "$REVIEW" = 1 ] && [ ! -f .claude/state/reviewed ] && [ "$ONCE" = 0 ]; then
  log "final review session"
  if run_claude prompts/final-review.md "review"; then touch .claude/state/reviewed; fi
fi

# ---------------------------------------------------------------- summary
echo
log "finished. status=$(status)"
echo "  commits on $BRANCH : $(git rev-list --count HEAD 2>/dev/null)"
echo "  tags               : $(git tag --list | tr '\n' ' ')"
echo "  APK                : $( [ -f dist/SplitTrip-v1.apk ] && echo dist/SplitTrip-v1.apk || echo '(not built yet)')"
echo "  logs               : $LOGDIR"
echo "  next               : read docs/PROGRESS.md, run scripts/check.sh --full, review the diff, then push the branch yourself"
