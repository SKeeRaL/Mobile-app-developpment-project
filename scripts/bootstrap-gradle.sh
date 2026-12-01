#!/usr/bin/env bash
# Creates the Gradle wrapper (gradlew + gradle/wrapper/*) without requiring Gradle to be installed.
# Usage: scripts/bootstrap-gradle.sh <gradle-version>      e.g. scripts/bootstrap-gradle.sh 8.14.3
# Uses a system `gradle` if there is one, otherwise downloads the official distribution into .tools/ (git-ignored).
set -euo pipefail
cd "$(dirname "$0")/.."
v=${1:?usage: bootstrap-gradle.sh <gradle-version>}

if [ -x ./gradlew ]; then echo "wrapper already present"; exit 0; fi

if command -v gradle >/dev/null 2>&1; then
  g=gradle
else
  mkdir -p .tools
  g=".tools/gradle-$v/bin/gradle"
  if [ ! -x "$g" ]; then
    scripts/fetch.sh "https://services.gradle.org/distributions/gradle-$v-bin.zip" ".tools/gradle-$v.zip"
    if command -v unzip >/dev/null 2>&1; then
      unzip -q ".tools/gradle-$v.zip" -d .tools
    else
      python3 -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' ".tools/gradle-$v.zip" .tools
      chmod +x "$g"
    fi
  fi
fi

"$g" wrapper --gradle-version "$v" --distribution-type bin
echo "wrapper created: $(./gradlew --version 2>/dev/null | grep -m1 '^Gradle' || echo 'run ./gradlew --version')"
