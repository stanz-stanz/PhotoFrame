#!/usr/bin/env bash
# Shared by scripts that reboot a provisioned device. Source after env.sh.

# pf_frame_after_boot <package>: reboots, waits for boot, and checks the frame
# is in front and locked. With a USB data cable, the reference tablet's ROM opens its
# USB chooser at boot and Android then doesn't start HOME (decision D-018);
# the chooser is dismissed with Home, as a person would, and that is reported.
pf_frame_after_boot() {
    local pkg="$1" re
    re="$pkg/(local\.photoframe)?\.(FrameActivity|HomeAlias)"
    resumed() { "$ADB" shell dumpsys activity activities | tr -d '\r' | grep -m1 mResumedActivity; }
    "$ADB" reboot
    "$ADB" wait-for-device
    until [[ "$("$ADB" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; do sleep 2; done
    for _ in $(seq 1 15); do
        resumed | grep -qE "$re" && break
        sleep 2
    done
    if resumed | grep -q 'UsbSettings'; then
        echo "note: the USB chooser covered the frame (USB data cable, D-018); pressing Home"
        "$ADB" shell input keyevent KEYCODE_HOME
        sleep 4
    fi
    resumed | grep -qE "$re" || pf_die "the frame is not in front after the reboot: $(resumed)"
    "$ADB" shell dumpsys activity activities | grep -q 'mLockTaskModeState=LOCKED' ||
        pf_die "lock task is not active after the reboot"
}
