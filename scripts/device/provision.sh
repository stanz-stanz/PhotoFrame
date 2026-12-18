#!/usr/bin/env bash
# Makes the app device owner, so it runs as a kiosk (task 10.1, design D7).
#
# Stops at the first failure:
#   1. adb sees the device as authorised;
#   2. no accounts, one user, no secure lock screen;
#   3. installs the build (install -r);
#   4. dpm set-device-owner;
#   5. dumpsys device_policy shows the app as device owner.
# Then starts the frame, which provisions itself (status bar, keyguard, HOME),
# and reboots once: until then the old launcher's task stays in the history,
# and Android resumes it instead of the frame when the app process dies
# (decision D-017). After the reboot the frame must be the first screen.
#
# Usage: scripts/device/provision.sh [debug|release]   (default: release)
# Set ANDROID_SERIAL when more than one device is attached.
# Undo a debug build with scripts/device/release-debug.sh. A release build is
# released from its maintenance screen.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/boot.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/boot.sh"

variant="${1:-release}"
case "$variant" in
    debug) pkg="$PF_PACKAGE_DEBUG" ;;
    release) pkg="$PF_PACKAGE_RELEASE" ;;
    *) pf_die "unknown variant: $variant (debug or release)" ;;
esac
sh() { "$ADB" shell "$@" | tr -d '\r'; }

state="$("$ADB" get-state 2>/dev/null || true)"
[[ "$state" == device ]] || pf_die "device is '${state:-absent}', not authorised; accept the USB debugging prompt"

accounts="$(sh dumpsys account | sed -n 's/^ *Accounts: \([0-9]*\).*/\1/p' | head -n 1)"
[[ "$accounts" == 0 ]] || pf_die "the device has ${accounts:-unknown} accounts; dpm needs none (remove them in Settings)"
users="$(sh pm list users | grep -c 'UserInfo{' || true)"
[[ "$users" == 1 ]] || pf_die "the device has $users users; dpm needs exactly one"
# With no PIN, pattern or password, verifying an empty credential succeeds.
lock="$(sh locksettings verify 2>&1 || true)"
[[ "$lock" == *"verified successfully"* ]] || pf_die "secure lock screen set ($lock); remove the PIN, pattern or password first"
echo "checks passed: authorised, no accounts, one user, no secure lock screen"

"$REPO_ROOT/scripts/device/install.sh" "$variant"
sh dpm set-device-owner "$pkg/local.photoframe.kiosk.FrameAdmin"
sh dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$pkg" ||
    pf_die "dumpsys device_policy does not show $pkg as device owner"
sh am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
sleep 3
pf_frame_after_boot "$pkg"
echo "PROVISIONED: $pkg is device owner, the first screen after a reboot, and locked"
