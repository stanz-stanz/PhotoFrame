#!/usr/bin/env bash
# Builds and installs the app on the one attached device (task 3.3).
#
# Usage: scripts/device/install.sh [debug|release]   (default: debug)
# Set ANDROID_SERIAL when more than one device is attached.
#
# Uses `adb install -r`, which replaces the app and keeps its data. A release
# build only installs over a release build signed with the same key, which is
# also how a provisioned tablet is updated or recovered (design D7, D12).

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

variant="${1:-debug}"
"$REPO_ROOT/scripts/dev/build.sh" "$variant"
apk="$REPO_ROOT/app/build/outputs/apk/$variant/app-$variant.apk"

"$ADB" start-server >/dev/null
count="$("$ADB" devices | awk 'NR > 1 && $2 == "device"' | wc -l | tr -d ' ')"
[[ -n "${ANDROID_SERIAL:-}" || "$count" -eq 1 ]] || pf_die "expected exactly one attached device, found $count; set ANDROID_SERIAL"

"$ADB" install -r "$apk"

case "$variant" in
    debug) package="$PF_PACKAGE_DEBUG" ;;
    release) package="$PF_PACKAGE_RELEASE" ;;
esac
"$ADB" shell pm path "$package" >/dev/null || pf_die "$package is not installed after install"
echo "Installed $package"

# On a provisioned device, start the updated frame. After a broken update
# Android's crash-loop guard can finish the new frame as it starts, leaving
# the stock launcher in front (task 10.5).
if "$ADB" shell dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$package"; then
    sleep 2
    "$ADB" shell am start -n "$package/local.photoframe.FrameActivity" >/dev/null
    echo "Started the frame"
fi
