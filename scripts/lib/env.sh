#!/usr/bin/env bash
# Shared environment for project scripts. Source it; don't run it.
#
# Resolves the Android SDK from local.properties (sdk.dir) and uses the SDK's
# own adb, so every script talks to one adb server (docs/decisions.md, D-001).
# Nothing here depends on the user's shell profile.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export REPO_ROOT

pf_die() {
    echo "error: $*" >&2
    exit 1
}

pf_sdk_dir() {
    local props="$REPO_ROOT/local.properties"
    [[ -f "$props" ]] || pf_die "local.properties not found; create it with sdk.dir=<Android SDK path>"
    local dir
    dir="$(sed -n 's/^sdk\.dir=//p' "$props" | tail -n 1)"
    [[ -n "$dir" && -d "$dir" ]] || pf_die "sdk.dir in local.properties is missing or not a directory"
    echo "$dir"
}

SDK_DIR="$(pf_sdk_dir)"
export SDK_DIR
export ANDROID_HOME="$SDK_DIR"

ADB="$SDK_DIR/platform-tools/adb"
[[ -x "$ADB" ]] || pf_die "SDK adb not found at $ADB; run a Gradle build once to install platform-tools"
export ADB

EMULATOR="$SDK_DIR/emulator/emulator"
export EMULATOR

JAVA_HOME="$(/usr/libexec/java_home -v 17 2>/dev/null)" || pf_die "JDK 17 not found"
export JAVA_HOME

# Package names (design D12).
export PF_PACKAGE_RELEASE="local.photoframe"
export PF_PACKAGE_DEBUG="local.photoframe.debug"
