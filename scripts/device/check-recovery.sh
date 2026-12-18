#!/usr/bin/env bash
# Recovery from a broken update on a provisioned device (task 10.5).
#
# Builds a release that crashes at start (-Pphotoframe.crashOnStart), signed
# with the same key, installs it over the provisioned frame with install -r,
# and checks that it crashes and that the app is still device owner. Then
# installs the normal release with scripts/device/install.sh and checks that
# the frame comes back, in front and locked, still device owner.
#
# Usage: scripts/device/check-recovery.sh
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

pkg="$PF_PACKAGE_RELEASE"
apk="$REPO_ROOT/app/build/outputs/apk/release/app-release.apk"
sh() { "$ADB" shell "$@" | tr -d '\r'; }
owner() { sh dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$pkg"; }
in_front() { sh dumpsys activity activities | grep -m1 mResumedActivity | grep -qE "$pkg/(local\.photoframe)?\.(FrameActivity|HomeAlias)"; }

owner || pf_die "$pkg is not device owner; provision it first (scripts/device/provision.sh release)"

echo "== installing a release that crashes at start"
(cd "$REPO_ROOT" && ./gradlew -q :app:assembleRelease -Pphotoframe.crashOnStart --rerun-tasks >/dev/null)
"$ADB" logcat -c
"$ADB" install -r "$apk" | tail -n 1
sh am start -n "$pkg/local.photoframe.FrameActivity" >/dev/null || true
sleep 10
crashes="$("$ADB" logcat -d | grep -c 'deliberate crash at start' || true)"
((crashes > 0)) || pf_die "the broken build did not crash"
echo "ok: the broken build crashes ($crashes crash lines in 10 s)"
owner || pf_die "device owner was lost after the broken update"
echo "ok: still device owner"

echo "== fixing it with install.sh"
"$REPO_ROOT/scripts/device/install.sh" release >/dev/null
for _ in $(seq 1 15); do in_front && break; sleep 2; done
sleep 3
in_front || pf_die "the frame did not come back after the fix"
sh dumpsys activity activities | grep -q 'mLockTaskModeState=LOCKED' || pf_die "lock task is not active after the fix"
owner || pf_die "device owner was lost after the fix"
echo "RECOVERY PASS: the fixed build runs, locked, and $pkg is still device owner"
