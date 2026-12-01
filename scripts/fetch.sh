#!/usr/bin/env bash
# The only way Claude downloads things during the autonomous build (curl itself is denied in .claude/settings.json).
# Usage: scripts/fetch.sh <url> <dest-file | ->      ("-" prints to stdout)
# Only a short allowlist of hosts is accepted. Edit the list here (by a human) if a new source is really needed.
set -euo pipefail
url=${1:?usage: fetch.sh <url> <dest|->}
dest=${2:?usage: fetch.sh <url> <dest|->}

case "$url" in *..*|*[[:space:]]*) echo "fetch.sh: refused (suspicious url): $url" >&2; exit 2;; esac
case "$url" in
  https://services.gradle.org/*|\
  https://downloads.gradle.org/*|\
  https://dl.google.com/dl/android/maven2/*|\
  https://repo.maven.apache.org/maven2/*|\
  https://repo1.maven.org/maven2/*|\
  https://plugins.gradle.org/m2/*|\
  https://github.com/google/fonts/*|\
  https://raw.githubusercontent.com/google/fonts/*|\
  https://api.github.com/repos/google/fonts/*|\
  https://open.er-api.com/*|\
  https://api.frankfurter.dev/*|\
  https://api.frankfurter.app/*) ;;
  *) echo "fetch.sh: host/path not allowed: $url" >&2; exit 2;;
esac

if [ "$dest" = "-" ]; then
  curl -fsSL --max-time 120 "$url"
else
  mkdir -p "$(dirname "$dest")"
  curl -fsSL --max-time 600 -o "$dest" "$url"
  echo "saved $dest ($(wc -c < "$dest") bytes)"
fi
