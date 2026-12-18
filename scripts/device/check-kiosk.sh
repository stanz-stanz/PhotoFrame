#!/usr/bin/env bash
# Checks the kiosk on a provisioned device (task 10.1):
#   - the app is device owner and the frame is pinned with lock task;
#   - Home, Back, Recents and the notification shade don't leave the frame;
#   - after a crash, and for a debug build after a plain kill, the frame is
#     back within 10 seconds.
#   - "Open Android settings" on the maintenance screen opens Settings inside
#     lock task, and Back brings the frame back locked (D-023).
# With --reboot it also reboots, checks the frame is the first screen, and
# repeats the recovery checks.
#
# Usage: scripts/device/check-kiosk.sh [debug|release] [--reboot]   (default: release)
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/boot.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/boot.sh"

variant=release
reboot=no
for arg in "$@"; do
    case "$arg" in
        debug) variant=debug ;;
        release) variant=release ;;
        --reboot) reboot=yes ;;
        *) pf_die "unknown argument: $arg" ;;
    esac
done
[[ "$variant" == debug ]] && pkg="$PF_PACKAGE_DEBUG" || pkg="$PF_PACKAGE_RELEASE"
sh() { "$ADB" shell "$@" | tr -d '\r'; }

# dumpsys prints the release build's components in short form: local.photoframe/.HomeAlias
frame_re="$pkg/(local\.photoframe)?\.(FrameActivity|HomeAlias)"
# The frame is the resumed activity and has the window focus, so an open shade
# or a dialog over it counts as not in front.
in_front() {
    sh dumpsys activity activities | grep -m1 'mResumedActivity' | grep -qE "$frame_re" &&
        sh dumpsys window | grep -m1 'mCurrentFocus' | grep -qE "$frame_re"
}
locked() { sh dumpsys activity activities | grep -q 'mLockTaskModeState=LOCKED'; }
expect_front() {
    sleep 2
    in_front || pf_die "the frame is not in front after $1"
    echo "ok: $1"
}

sh dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$pkg" || pf_die "$pkg is not device owner"
in_front || pf_die "the frame is not in front"
locked || pf_die "lock task is not active"
echo "ok: device owner, frame in front, lock task LOCKED"

sh input keyevent KEYCODE_HOME
expect_front "Home"
sh input keyevent KEYCODE_BACK
expect_front "Back"
sh input keyevent KEYCODE_APP_SWITCH
expect_front "Recents"
sh cmd statusbar expand-notifications
expect_front "notification shade"
sh cmd statusbar collapse

# back_within <what> <old pid>: the frame is back, in a new process, within 10 s.
back_within() {
    for second in $(seq 1 10); do
        sleep 1
        now="$(sh pidof "$pkg" || true)"
        if [[ -n "$now" && "$now" != "$2" ]] && in_front; then
            echo "ok: back within $second s after $1 (pid $2 -> $now)"
            return
        fi
    done
    pf_die "the frame was not back within 10 s after $1"
}

# Recovery after a crash, and for a debug build after a plain process death,
# as when Android kills the app (without root, only a debuggable app can be
# killed from the shell).
recovery() {
    local pid
    pid="$(sh pidof "$pkg")"
    sh am crash "$pkg" >/dev/null 2>&1
    back_within "a crash" "$pid"
    if [[ "$variant" == debug ]]; then
        sleep 3
        pid="$(sh pidof "$pkg")"
        sh run-as "$pkg" kill -9 "$pid"
        back_within "a kill" "$pid"
    fi
}
# open_android_settings: the corner hold, then the maintenance screen's button.
open_android_settings() {
    local work x y
    work="$(mktemp -d)"
    sh input swipe 20 20 20 20 6000 # the 5-second corner hold
    sleep 1
    sh uiautomator dump /sdcard/pf-ui.xml >/dev/null 2>&1 || true
    "$ADB" pull /sdcard/pf-ui.xml "$work/ui.xml" >/dev/null 2>&1
    read -r x y < <(python3 "$REPO_ROOT/scripts/device/ui_find.py" "$work/ui.xml" text-contains "Open Android settings") ||
        pf_die "no Open Android settings button on the maintenance screen"
    rm -rf "$work"
    sh input tap "$x" "$y"
    sleep 3
    sh dumpsys window | grep -m1 'mCurrentFocus' | grep -q 'com.android.settings' || pf_die "Android Settings is not in front"
    locked || pf_die "lock task ended with Settings open"
}
# "Open Android settings" on the maintenance screen (D-023): Settings comes up
# inside lock task, and Back brings the frame back, locked, still device owner,
# with no Settings task left (Home leaves one behind: D-023). The recovery
# checks run after it.
android_settings() {
    sh am force-stop com.android.settings # no Settings task from an earlier run
    open_android_settings
    sh input keyevent KEYCODE_BACK
    sleep 3
    { in_front && locked; } || pf_die "the frame is not back and locked after Back in Settings"
    sh dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$pkg" || pf_die "no longer device owner"
    sh dumpsys activity activities | grep -q "Run #.*com.android.settings" && pf_die "a Settings task is left after Back"
    echo "ok: Open Android settings: Settings in lock task; Back brings the frame back, locked, device owner, no Settings task left"
}
android_settings

recovery

if [[ "$reboot" == yes ]]; then
    pf_frame_after_boot "$pkg"
    echo "ok: first screen after reboot, lock task LOCKED"
    recovery
fi
echo "KIOSK PASS"
