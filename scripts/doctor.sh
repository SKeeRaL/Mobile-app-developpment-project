#!/usr/bin/env bash
# Environment check for the autonomous build. Run it before the first launch.
#   scripts/doctor.sh           static checks (no cost)
#   scripts/doctor.sh --live    also makes one tiny Claude call to prove login works
# Exit code = number of blocking problems ([!!]); 0 means ready.
cd "$(dirname "$0")/.." || exit 1
bad=0; warn=0
ok() { printf '  [ok] %s\n' "$*"; }
ko() { printf '  [!!] %s\n' "$*"; bad=$((bad + 1)); }
wa() { printf '  [--] %s\n' "$*"; warn=$((warn + 1)); }
hdr() { printf '\n%s\n' "$*"; }

hdr "Tools"
command -v git >/dev/null 2>&1 && ok "git $(git --version | awk '{print $3}')" || ko "git not found"
if command -v python3 >/dev/null 2>&1; then
  python3 -c 'import sys; sys.exit(0 if sys.version_info >= (3,8) else 1)' && ok "python3 $(python3 -V 2>&1 | awk '{print $2}')" || ko "python3 >= 3.8 required"
else ko "python3 not found (needed by the runner, the hook and the test-vector oracle)"; fi
command -v curl >/dev/null 2>&1 && ok "curl" || ko "curl not found (scripts/fetch.sh needs it)"
command -v unzip >/dev/null 2>&1 && ok "unzip" || wa "unzip not found (Gradle bootstrap falls back to python)"

hdr "Java"
if command -v java >/dev/null 2>&1; then
  vline=$(java -version 2>&1 | grep -m1 ' version "')
  v=$(printf '%s' "$vline" | sed -E 's/.*version "([0-9]+)(\.[0-9]+)?.*/\1/')
  if [ "${v:-0}" -ge 17 ] 2>/dev/null; then ok "java $v (JAVA_HOME=${JAVA_HOME:-unset})"; else ko "JDK 17+ required, found: ${vline:-unknown}. Install JDK 17 or 21 (Android Studio ships one: set JAVA_HOME to its jbr folder)"; fi
else ko "java not found. Install JDK 17 or 21 (or point JAVA_HOME to Android Studio's jbr)"; fi

hdr "Android SDK"
sdk=""
for c in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
  [ -n "$c" ] && [ -d "$c" ] && { sdk=$c; break; }
done
if [ -z "$sdk" ]; then
  ko "Android SDK not found. Install Android Studio (it installs the SDK) and set ANDROID_HOME, e.g. export ANDROID_HOME=\$HOME/Android/Sdk"
else
  ok "SDK at $sdk"
  [ -n "${ANDROID_HOME:-}" ] || wa "ANDROID_HOME is not set (Gradle will look for local.properties: add sdk.dir=$sdk or export ANDROID_HOME)"
  if [ -d "$sdk/licenses" ] && [ -n "$(ls -A "$sdk/licenses" 2>/dev/null)" ]; then ok "licenses accepted"; else wa "no license files in $sdk/licenses. The newer Android CLI says --licenses is no longer needed, so this may be fine: if the first Gradle build complains about licenses, accept them in Android Studio (SDK Manager) or install a package with the android CLI"; fi
  ls "$sdk/platforms" 2>/dev/null | grep -q 'android-' && ok "platforms: $(ls "$sdk/platforms" | tr '\n' ' ')" || wa "no platform installed yet (Gradle can download it once licenses are accepted)"
  [ -x "$sdk/platform-tools/adb" ] && ok "adb present" || wa "adb missing (optional: needed only for phone/emulator install)"
fi

hdr "Claude Code"
if command -v claude >/dev/null 2>&1; then
  ok "claude $(claude --version 2>/dev/null | head -n 1)"
  if claude --help 2>&1 | grep -q 'dontAsk'; then ok "supports --permission-mode dontAsk"; else ko "this Claude Code version does not list the dontAsk permission mode: update it (claude update)"; fi
  # Headless sessions IGNORE this repo's permission rules until the folder is trusted (dialog accepted once, interactively).
  trusted=$(python3 - "$PWD" <<'PY' 2>/dev/null
import json, os, sys
p = os.path.expanduser("~/.claude.json")
try:
    projects = json.load(open(p)).get("projects", {})
except Exception:
    print("unknown"); sys.exit(0)
d = os.path.realpath(sys.argv[1])
while True:
    if projects.get(d, {}).get("hasTrustDialogAccepted"):
        print("yes"); sys.exit(0)
    parent = os.path.dirname(d)
    if parent == d:
        break
    d = parent
print("no")
PY
)
  case "$trusted" in
    yes) ok "this folder is trusted by Claude Code (project permissions will be honoured)";;
    no)  ko "folder not trusted yet: headless runs would ignore .claude/settings.json and refuse every command. Run 'claude' once in $PWD, accept the trust dialog, then /exit";;
    *)   wa "could not read ~/.claude.json to check folder trust: make sure you ran 'claude' once in this folder and accepted the trust dialog";;
  esac
  if [ "${1:-}" = "--live" ]; then
    if out=$(claude -p "Reply with the single word: ready" --max-turns 1 --output-format json 2>&1) && printf '%s' "$out" | grep -qi 'ready'; then ok "login works (one tiny call made)"; else ko "Claude call failed: $(printf '%s' "$out" | tail -n 3)"; fi
  else wa "login not tested (run scripts/doctor.sh --live once: one small Claude call)"; fi
else ko "claude CLI not found in PATH"; fi

hdr "Git repository"
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  ok "branch $(git rev-parse --abbrev-ref HEAD 2>/dev/null) ; remote: $(git remote get-url origin 2>/dev/null || echo none)"
  [ -n "$(git config user.name)" ] && [ -n "$(git config user.email)" ] && ok "git identity: $(git config user.name) <$(git config user.email)>" || ko "git user.name / user.email not set"
else ko "not inside a git repository"; fi

hdr "Network"
for u in https://services.gradle.org https://dl.google.com/dl/android/maven2/ https://repo.maven.apache.org/maven2/ https://github.com; do
  # Any real HTTP answer (even 404/405 on a bare directory URL) proves the host is reachable; 000 = no connection.
  code=$(curl -s -o /dev/null -m 10 -w '%{http_code}' -I "$u" 2>/dev/null)
  case "$code" in ''|000) ko "cannot reach $u (no connection: check network / proxy / firewall)";; *) ok "$u reachable (http $code)";; esac
done
code=$(curl -s -o /dev/null -m 10 -w '%{http_code}' "https://open.er-api.com/v6/latest/KRW" 2>/dev/null)
case "$code" in 2*) ok "exchange-rate API reachable";; *) wa "exchange-rate API not reachable now (the server has a fallback table)";; esac

hdr "Machine"
avail=$(df -Pk . 2>/dev/null | awk 'NR==2{print int($4/1024/1024)}')
[ "${avail:-0}" -ge 15 ] && ok "${avail} GB free" || wa "only ${avail:-?} GB free here (Android builds need ~10-15 GB)"
if [ -r /proc/meminfo ]; then
  gb=$(awk '/MemTotal/{print int($2/1024/1024)}' /proc/meminfo)
  [ "${gb:-0}" -ge 8 ] && ok "${gb} GB RAM" || wa "only ${gb} GB RAM: Gradle + Android builds will be slow"
fi
wa "keep the laptop plugged in and disable sleep; the runner also asks the OS to stay awake when it can"

printf '\n%s blocking problem(s), %s warning(s).\n' "$bad" "$warn"
[ "$bad" -eq 0 ] && echo "Ready: scripts/run-autonomous.sh" || echo "Fix the [!!] lines, then rerun scripts/doctor.sh"
exit "$bad"
