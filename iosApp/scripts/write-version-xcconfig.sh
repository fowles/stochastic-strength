#!/bin/sh
# Writes Config/Version.xcconfig from gradle.properties' appVersionName / appVersionCode, the one
# source of the app version. Rewrites the file only when its contents change.
#
# --fail-if-changed: the Xcode pre-build phase. Xcode resolved build settings before this phase
# ran, so a build that just changed the file is using the stale version: fail it, and the next
# build picks the new one up.
set -eu

here="$(cd "$(dirname "$0")" && pwd)"
props="$here/../../gradle.properties"
out="$here/../Config/Version.xcconfig"

prop() {
    value="$(sed -n "s/^$1=//p" "$props" | tail -n 1)"
    if [ -z "$value" ]; then
        echo "error: $1 is missing from $props" >&2
        exit 1
    fi
    printf '%s' "$value"
}

name="$(prop appVersionName)"
code="$(prop appVersionCode)"
content="// Generated from gradle.properties by scripts/write-version-xcconfig.sh. Do not edit.
SS_MARKETING_VERSION = $name
SS_CURRENT_PROJECT_VERSION = $code"

if [ -f "$out" ] && [ "$(cat "$out")" = "$content" ]; then
    exit 0
fi
printf '%s\n' "$content" > "$out"
if [ "${1:-}" = "--fail-if-changed" ]; then
    echo "error: Version changed to $name ($code); build again." >&2
    exit 1
fi
