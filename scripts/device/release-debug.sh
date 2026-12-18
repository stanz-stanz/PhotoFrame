#!/usr/bin/env bash
# Undoes provisioning of the debug build, in the design D7 order, through the
# debug-only `release` extra of FrameActivity. Release builds are released
# from the maintenance screen instead.
#
# Usage: scripts/device/release-debug.sh
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

pkg="$PF_PACKAGE_DEBUG"
"$ADB" shell am start -W -n "$pkg/local.photoframe.FrameActivity" --ez release true >/dev/null
sleep 1
if "$ADB" shell dumpsys device_policy | tr -d '\r' | grep -A3 'Device Owner' | grep -q "package=$pkg"; then
    pf_die "$pkg is still device owner"
fi
echo "RELEASED: $pkg is no longer device owner"
