#!/usr/bin/env bash
# Project quality gate.
#   scripts/check.sh            quick: kit sanity + tests of the modules that exist
#   scripts/check.sh --full     adds lint, assembleDebug, screenshot verification and the server HTTP smoke test
# Exit code 0 only if everything that applies passes. Output is kept short; full logs go to logs/check/.
set -u -o pipefail
cd "$(dirname "$0")/.." || exit 1

MODE=quick
[ "${1:-}" = "--full" ] && MODE=full
mkdir -p logs/check
fail=0

section() { printf '\n== %s\n' "$*"; }
run() { # run <name> <command...>   (logs to logs/check/<name>.log, prints tail on failure)
  local name=$1; shift
  local log="logs/check/${name}.log"
  section "$name"
  if "$@" >"$log" 2>&1; then
    echo "ok"
  else
    echo "FAILED (full log: $log)"; tail -n 40 "$log"; fail=1
  fi
}

# --- kit sanity -------------------------------------------------------------
run oracle python3 docs/reference/reference.py --check
run kit-json python3 -c 'import json; json.load(open(".claude/settings.json"))'
run kit-shell bash -c 'for f in scripts/*.sh .claude/hooks/*.sh; do bash -n "$f" || exit 1; done'

# --- course constraints and hygiene ----------------------------------------
section "constraints"
violations=$(grep -rIiE 'firebase|supabase|appwrite|amplify|parse-server|splitwise' \
  --include='*.kts' --include='*.gradle' --include='*.toml' --include='*.xml' --include='*.json' \
  --exclude-dir='.git' --exclude-dir='build' --exclude-dir='.gradle' --exclude-dir='.tools' --exclude-dir='node_modules' \
  --exclude='SPEC.md' --exclude='DECISIONS.md' --exclude='settings.json' --exclude='vectors.json' . 2>/dev/null || true)
if [ -n "$violations" ]; then echo "forbidden BaaS reference in build files:"; echo "$violations" | head -n 10; fail=1; else echo "ok (no BaaS dependencies)"; fi

if [ -d core/src/main ]; then
  # Only comment-only lines are exempt (D-060): a rate is BigDecimal like any money value.
  floats=$(grep -rnE '\b(Double|Float)\b' core/src/main --include='*.kt' 2>/dev/null | grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|/?\*)' || true)
  if [ -n "$floats" ]; then echo "Double/Float used in :core main code (money must be Long/BigDecimal):"; echo "$floats" | head -n 10; fail=1; else echo "ok (no Double/Float in :core)"; fi
fi

ignored_src=$(git ls-files --others --ignored --exclude-standard -- '*.kt' '*.kts' '*.xml' '*.ttf' 2>/dev/null \
  | grep -vE '(^|/)(build|\.gradle|\.idea|\.kotlin|logs)/' || true)
if [ -n "$ignored_src" ]; then echo "source files hidden by .gitignore (would be missing from a clone):"; echo "$ignored_src" | head -n 10; fail=1; else echo "ok (no ignored source files)"; fi

secrets=$(git ls-files 2>/dev/null | xargs -r grep -IlE 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY|JWT_SECRET=[A-Za-z0-9]{16,}' 2>/dev/null || true)
if [ -n "$secrets" ]; then echo "possible secrets committed: $secrets"; fail=1; else echo "ok (no secrets in tracked files)"; fi

# --- gradle ------------------------------------------------------------------
if [ -x ./gradlew ]; then
  tasks=()
  [ -f core/build.gradle.kts ] && tasks+=(:core:test)
  grep -q 'kover' core/build.gradle.kts 2>/dev/null && tasks+=(:core:koverVerify)
  [ -f server/build.gradle.kts ] && tasks+=(:server:test)
  [ -f app/build.gradle.kts ] && tasks+=(:app:testDebugUnitTest)
  if [ "$MODE" = full ]; then
    [ -f app/build.gradle.kts ] && tasks+=(:app:lintDebug :app:assembleDebug)
  fi
  if [ ${#tasks[@]} -gt 0 ]; then
    run gradle ./gradlew --console=plain --warning-mode=summary "${tasks[@]}"
  else
    section "gradle"; echo "no modules yet (bootstrap phase)"
  fi
  if [ "$MODE" = full ] && [ -f app/build.gradle.kts ]; then
    verify=""
    for t in verifyRoborazziDebug verifyPaparazziDebug; do
      if ./gradlew :app:tasks --all --console=plain -q 2>/dev/null | grep -q "^$t\b"; then verify=$t; break; fi
    done
    if [ -n "$verify" ]; then run screenshots ./gradlew --console=plain ":app:$verify"; else section "screenshots"; echo "no screenshot verify task configured yet"; fi
  fi
  if [ "$MODE" = full ] && [ -x scripts/smoke.sh ]; then run smoke scripts/smoke.sh; fi
else
  section "gradle"; echo "no Gradle wrapper yet (bootstrap phase)"
fi

echo
if [ "$fail" -eq 0 ]; then echo "CHECK PASSED ($MODE)"; else echo "CHECK FAILED ($MODE)"; fi
exit "$fail"
