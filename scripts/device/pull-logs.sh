#!/usr/bin/env bash
# Copies the frame's log files from the device to the Mac (diagnostics spec:
# readable with adb pull, no root, release build).
#
# Usage: scripts/device/pull-logs.sh [release|debug] [destination]
# Default: release, into build/device-logs/<timestamp>/. Set ANDROID_SERIAL
# when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

case "${1:-release}" in
    release) package="$PF_PACKAGE_RELEASE" ;;
    debug) package="$PF_PACKAGE_DEBUG" ;;
    *) pf_die "usage: $0 [release|debug] [destination]" ;;
esac
dest="${2:-$REPO_ROOT/build/device-logs/$(date '+%Y%m%d-%H%M%S')}"
source_dir="/storage/emulated/0/Android/data/$package/files/logs"

mkdir -p "$dest"
"$ADB" pull "$source_dir/." "$dest" >/dev/null || pf_die "no logs at $source_dir (is $package installed and started?)"
ls -l "$dest"
