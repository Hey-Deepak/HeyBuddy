#!/bin/bash
# Writes iosApp/Config/Analytics.xcconfig (git-ignored) from local.properties.
# Run once before building the iOS app; an empty value builds it with Clarity off.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
props="$root/local.properties"
out="$root/iosApp/Config/Analytics.xcconfig"

value() {
  [ -f "$props" ] || return 0
  grep -E "^$1=" "$props" | head -1 | cut -d= -f2- | tr -d '[:space:]' || true
}

{
  echo "// Written by scripts/ios-config.sh from local.properties. Do not commit."
  echo "HEYBUDDY_CLARITY_PROJECT_ID = $(value heybuddy.clarity.appProjectId)"
} > "$out"
echo "Wrote ${out#"$root"/}"
