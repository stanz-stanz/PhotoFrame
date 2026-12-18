#!/usr/bin/env bash
# Checks the settings panel on a provisioned device in lock task mode
# (task 12.4, design D15):
#   - a swipe from the left edge opens the panel;
#   - the on-screen keyboard appears for a text field, the frame stays
#     pinned, the Caption field is panned above the keyboard, and the system
#     bars are hidden again after the panel closes;
#   - the day picker and the night time picker open and close in lock task;
#   - debug only: a saved interval of 45 s is applied (settings.saved, and
#     the time between photos measured on screen).
#
# debug: the emulator. Stages two photos on a card without a PhotoFrame
# folder (removed on exit) and clears the saved settings first and after.
# release: the tablet. Every change in the panel is saved at once, so on the
# owner's tablet it changes nothing: it only opens the panel and closes it.
# Screenshots go to docs/screens/settings/ (debug) or build/screens/settings/
# (release, not committed: they show the owner's photos).
#
# Usage: scripts/device/check-settings.sh [debug|release]   (default: release)
# Set ANDROID_SERIAL when more than one device is attached.

# "cond && pass ... || fail ..." is safe here: pass and fail always succeed.
# shellcheck disable=SC2015

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/stage.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/stage.sh"

variant="${1:-release}"
case "$variant" in
    debug) pkg="$PF_PACKAGE_DEBUG" ;;
    release) pkg="$PF_PACKAGE_RELEASE" ;;
    *) pf_die "usage: $0 [debug|release]" ;;
esac
find_py="$REPO_ROOT/scripts/device/ui_find.py"
pixels="$REPO_ROOT/scripts/device/pixels.py"
# Release runs show the owner's photos behind the panel: keep them out of the repository.
if [[ "$variant" == debug ]]; then shots="$REPO_ROOT/docs/screens/settings"; else shots="$REPO_ROOT/build/screens/settings"; fi
mkdir -p "$shots"
work="$(mktemp -d)"
fails=0
pass() { echo "PASS  $*"; }
fail() { echo "FAIL  $*"; fails=$((fails + 1)); }
shot() { "$ADB" exec-out screencap -p >"$shots/$1.png"; echo "      screenshot ${shots#"$REPO_ROOT/"}/$1.png"; }
dump() { "$ADB" shell uiautomator dump /sdcard/pf-ui.xml >/dev/null 2>&1 || true; "$ADB" pull /sdcard/pf-ui.xml "$work/ui.xml" >/dev/null 2>&1; }
# tap <text|desc|class|text-contains> <value>: taps the first matching view on screen.
tap() {
    local x y
    dump
    read -r x y < <(python3 "$find_py" "$work/ui.xml" "$1" "$2") || { echo "      no view with $1 '$2'"; return 1; }
    "$ADB" shell input tap "$x" "$y"
    sleep 1
}
on_screen() { dump; python3 "$find_py" "$work/ui.xml" "$1" "$2" >/dev/null; }
locked() { "$ADB" shell dumpsys activity activities | grep -q "mLockTaskModeState=LOCKED"; }
focused() { "$ADB" shell dumpsys window | grep -m1 mCurrentFocus | grep -q "u0 $pkg/"; } # FrameActivity or its HOME alias
keyboard_shown() { "$ADB" shell dumpsys input_method | grep -q "mInputShown=true"; }
# The frame's own window asks for hidden bars: FULLSCREEN (0x4) and HIDE_NAVIGATION (0x2).
bars_hidden() {
    local flags
    flags="$("$ADB" shell dumpsys window | tr -d '\r' | sed -n 's/.*mLastSystemUiFlags=0x\([0-9a-f]*\).*/\1/p' | head -n 1)"
    [[ -n "$flags" ]] && (((16#$flags & 0x6) == 0x6))
}
open_panel() {
    "$ADB" shell input swipe 3 $((height / 2)) 500 $((height / 2)) 300
    sleep 1
}
colour() {
    local r g b
    read -r r g b < <(python3 "$pixels" centre "$1")
    if ((r > 200 && g < 50 && b < 50)); then echo red
    elif ((b > 200 && r < 50 && g < 50)); then echo blue
    else echo other; fi
}

"$ADB" shell dumpsys device_policy | grep -q "admin=ComponentInfo{$pkg/" || pf_die "$pkg is not device owner; run scripts/device/provision.sh $variant"

if [[ "$variant" == debug ]]; then
    pf_stage_folder
    pf_stage_photo red.jpg ff0000
    pf_stage_photo blue.jpg 0000ff
    clear_saved() { "$ADB" shell run-as "$pkg" rm -f files/frame.json files/frame.json.tmp; }
    clear_saved
    trap 'clear_saved; pf_stage_cleanup; rm -rf "$work"' EXIT
    pf_start_frame
else
    trap 'rm -rf "$work"' EXIT
    "$ADB" logcat -c
fi
sleep 10 # past the "Screen pinned" toasts of the restart, kept out of the screenshots
locked && focused || pf_die "the frame is not in front and locked"
# The height in the current rotation (wm size gives the portrait size on the tablet).
height="$("$ADB" shell dumpsys window displays | grep -o 'cur=[0-9]*x[0-9]*' | head -n 1 | cut -dx -f2)"

echo "== the swipe from the left edge opens the panel"
open_panel
on_screen text "Seconds per photo" && pass "panel open after the edge swipe" || fail "panel not open after the edge swipe"
shot panel

if [[ "$variant" == release ]]; then
    tap desc "Close" || true
    sleep 1
    ! on_screen text "Seconds per photo" && pass "Close closed the panel" || fail "panel still open after Close"
    bars_hidden && locked && focused && pass "bars hidden, frame in front and locked" || fail "bars or lock task wrong after Close"
    echo
    ((fails == 0)) && echo "SETTINGS: all checks passed" || { echo "SETTINGS: $fails check(s) failed"; exit 1; }
    exit 0
fi

echo "== the keyboard in lock task mode"
tap text-contains "Add mode" && tap class android.widget.EditText || true
sleep 1
keyboard_shown && pass "on-screen keyboard shown for the mode name" || fail "no on-screen keyboard"
locked && focused && pass "still pinned with the keyboard up" || fail "lost lock task or focus with the keyboard up"
shot keyboard
"$ADB" shell input keyevent KEYCODE_BACK # hides the keyboard
sleep 1
tap desc "Caption" || true
sleep 1
read -r _ cy < <(dump; python3 "$find_py" "$work/ui.xml" desc "Caption") || cy=99999
# A landscape keyboard covers about the lower 40 % (y 480 of 800 on the tablet and the emulator).
keyboard_shown && ((cy < height * 6 / 10)) && pass "Caption field above the keyboard (y $cy of $height)" ||
    fail "Caption field hidden by the keyboard (y $cy of $height)"
shot caption-keyboard
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1

echo "== the pickers in lock task mode"
tap text "Day" && shot picker-day && tap text "OK" || true
locked && focused && pass "day picker: frame still pinned after OK" || fail "day picker: lost lock task or focus"
tap desc "Close" || true # keeps the new mode: everything is saved at once
sleep 1
! on_screen text "Seconds per photo" && pass "Close closed the panel" || fail "panel still open after Close"
bars_hidden && pass "system bars hidden again" || fail "system bars not hidden after the panel closed"
locked && focused && pass "frame in front and locked" || fail "frame not in front and locked"
open_panel
tap class android.widget.Switch && tap text "Screen off from" && shot picker-time && tap text "OK" || true
locked && focused && pass "time picker: frame still pinned after OK" || fail "time picker: lost lock task or focus"
tap desc "Close" || true
sleep 1
bars_hidden && locked && focused && pass "after the time picker: bars hidden, frame locked" || fail "after the time picker: bars or lock task wrong"

if [[ "$variant" == debug ]]; then
    echo "== a saved interval is applied (30 s -> 45 s)"
    clear_saved # the mode and night saved above would put confetti over the timing
    pf_start_frame
    sleep 10
    open_panel
    tap text "+" && tap desc "Close" || true
    sleep 1
    saved="$("$ADB" logcat -d -s PhotoFrame | tr -d '\r' | grep '"settings.saved"' | tail -n 1 || true)"
    grep -q '"intervalSeconds":45' <<<"$saved" && pass "settings.saved: $(grep -o '"fields":{[^}]*}' <<<"$saved")" || fail "settings.saved: '$saved'"
    ! on_screen text "Seconds per photo" && pass "panel closed after Close" || fail "panel still open after Close"
    # Seconds between colour changes over 120 s; each should be about 45.
    last="" since="" gaps=""
    end=$(($(date +%s) + 120))
    while (($(date +%s) < end)); do
        "$ADB" exec-out screencap >"$work/s.raw"
        c="$(colour "$work/s.raw")"
        now=$(date +%s)
        if [[ "$c" != other && "$c" != "$last" ]]; then
            [[ -n "$last" && -n "$since" ]] && gaps="$gaps $((now - since))"
            [[ -n "$last" ]] && since=$now
            last="$c"
        fi
    done
    echo "      seconds between changes:$gaps"
    ok=yes
    [[ -n "$gaps" ]] || ok=no
    for g in $gaps; do ((g >= 42 && g <= 48)) || ok=no; done
    [[ "$ok" == yes ]] && pass "photos change about every 45 s" || fail "interval not applied ($gaps)"

    echo "== caption background (60 % -> 40 %), text size (34 -> 38) and font (Serif)"
    open_panel
    tap desc "Less Background" && tap desc "Less Background" || true
    tap desc "More Text size" || true
    tap text "Font" && shot font-picker && tap text "Serif" || true
    sleep 1
    style="$("$ADB" shell run-as "$pkg" cat files/frame.json 2>/dev/null | grep -o '"captionStyle":{[^}]*}' || true)"
    [[ "$style" == '"captionStyle":{"backgroundOpacity":40,"font":"serif","textSize":38}' ]] && pass "saved $style" || fail "captionStyle saved: '$style'"
    locked && focused && pass "font picker: frame still pinned" || fail "font picker: lost lock task or focus"
    shot caption-style
    tap desc "Close" || true
fi

echo
((fails == 0)) && echo "SETTINGS: all checks passed" || { echo "SETTINGS: $fails check(s) failed"; exit 1; }
