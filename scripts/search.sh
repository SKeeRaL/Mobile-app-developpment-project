#!/usr/bin/env bash
# Read-only search helper for sessions where the Grep/Glob tools are not exposed.
#   scripts/search.sh grep <regex> [path...]     recursive grep with line numbers (skips build dirs)
#   scripts/search.sh ls <path> [maxdepth]        list files under a path (default depth 2)
set -uo pipefail
cmd=${1:?usage: search.sh grep|ls ...}; shift
case "$cmd" in
  grep)
    re=${1:?regex}; shift
    [ $# -eq 0 ] && set -- .
    grep -rnIE --exclude-dir=.git --exclude-dir=build --exclude-dir=.gradle --exclude-dir=.tools "$re" "$@" | head -n 200
    ;;
  ls)
    find "${1:?path}" -maxdepth "${2:-2}" -not -path '*/.git/*' -not -path '*/build/*' -not -path '*/.gradle/*' | sort | head -n 300
    ;;
  *) echo "unknown command: $cmd" >&2; exit 2;;
esac
