#!/usr/bin/env bash
# Prints the most recent versions published for each dependency used by the build, to help pick stable versions.
# Usage: scripts/versions.sh [group:artifact ...]   (no args = the project's default list)
# Reads maven-metadata.xml through scripts/fetch.sh (allowlisted hosts only). Shows the last 8 versions, newest last.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

google=https://dl.google.com/dl/android/maven2
central=https://repo.maven.apache.org/maven2
plugins=https://plugins.gradle.org/m2

default=(
  "google:com.android.tools.build:gradle"
  "central:org.jetbrains.kotlin:kotlin-gradle-plugin"
  "google:androidx.compose:compose-bom"
  "google:androidx.activity:activity-compose"
  "google:androidx.navigation:navigation-compose"
  "google:androidx.lifecycle:lifecycle-runtime-compose"
  "google:androidx.core:core-ktx"
  "google:androidx.datastore:datastore-preferences"
  "google:androidx.appcompat:appcompat"
  "google:androidx.core:core-splashscreen"
  "central:io.ktor:ktor-server-core"
  "central:org.jetbrains.exposed:exposed-core"
  "central:org.xerial:sqlite-jdbc"
  "central:org.jetbrains.kotlinx:kotlinx-serialization-json"
  "central:org.jetbrains.kotlinx:kotlinx-coroutines-core"
  "central:org.jetbrains.kotlinx:kotlinx-datetime"
  "central:at.favre.lib:bcrypt"
  "central:ch.qos.logback:logback-classic"
  "central:org.junit.jupiter:junit-jupiter"
  "central:org.junit:junit-bom"
  "central:junit:junit"
  "central:io.github.takahirom.roborazzi:roborazzi"
  "central:org.robolectric:robolectric"
  "central:org.jetbrains.kotlinx:kover-gradle-plugin"
  "central:org.jetbrains.kotlinx:kotlinx-coroutines-test"
)

[ $# -gt 0 ] && default=("$@")

for spec in "${default[@]}"; do
  repo=${spec%%:*}; ga=${spec#*:}
  case "$repo" in google) base=$google;; central) base=$central;; plugins) base=$plugins;; *) base=$central; ga=$spec;; esac
  g=${ga%%:*}; a=${ga#*:}
  url="$base/${g//.//}/$a/maven-metadata.xml"
  xml=$(scripts/fetch.sh "$url" - 2>/dev/null) || { printf '%-60s FETCH FAILED\n' "$ga"; continue; }
  rel=$(printf '%s' "$xml" | sed -n 's:.*<release>\(.*\)</release>.*:\1:p' | head -n1)
  last=$(printf '%s' "$xml" | grep -o '<version>[^<]*</version>' | sed 's:</*version>::g' | tail -n 8 | tr '\n' ' ')
  printf '%-55s release=%-14s recent: %s\n' "$ga" "${rel:-?}" "$last"
done
