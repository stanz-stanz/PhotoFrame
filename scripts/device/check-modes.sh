#!/usr/bin/env bash
# Checks modes in the settings panel through the screen, as the owner uses it
# (design D15): every change is saved at once, with no Save button.
#   - two added modes are both saved, and exactly one is marked "Active now";
#   - deleting a mode and closing the panel with a swipe keeps the delete;
#   - deleting the last mode leaves no mode active.
#
# Runs the debug build (provisioned or not) on a card without a PhotoFrame
# folder (the emulator's), through a temporary folder removed on exit. Clears
# the saved settings before and after. Screenshot: docs/screens/settings/modes.png.
#
# Usage: scripts/device/check-modes.sh
# Set ANDROID_SERIAL when more than one device is attached.

# "cond && pass ... || fail ..." is safe here: pass and fail always succeed.
# shellcheck disable=SC2015

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/stage.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/stage.sh"
# shellcheck source=ui.sh
source "$(dirname "${BASH_SOURCE[0]}")/ui.sh"

pkg="$PF_PACKAGE_DEBUG"
fails=0
pass() { echo "PASS  $*"; }
fail() { echo "FAIL  $*"; fails=$((fails + 1)); }
saved_modes() { "$ADB" shell run-as "$pkg" cat files/frame.json 2>/dev/null | grep -o '"name":' | wc -l | tr -d ' '; } # each saved mode has one name
active_rows() { pf_ui_dump; grep -o 'text="Active now' "$pf_ui_dir/ui.xml" | wc -l | tr -d ' '; }
last_mode() { "$ADB" logcat -d -s PhotoFrame | tr -d '\r' | grep '"mode.changed"' | tail -n 1 | grep -o '"mode":"[^"]*"' || true; }
close_by_swipe() { "$ADB" shell input swipe 400 400 20 400 200; sleep 1; }
delete_mode() {
    pf_ui_swipe_panel
    pf_ui_tap text "$1"
    pf_ui_scroll_panel
    pf_ui_tap text "Delete mode"
    pf_ui_tap text "DELETE" || pf_ui_tap text "Delete"
    close_by_swipe
}

pf_stage_folder
pf_stage_photo red.jpg ff0000
"$ADB" shell run-as "$pkg" rm -f files/frame.json
trap '"$ADB" shell run-as "$pkg" rm -f files/frame.json; pf_stage_cleanup' EXIT
pf_start_frame
sleep 10

echo "== two modes on today, saved without a Save button"
pf_ui_swipe_panel
pf_ui_tap text-contains "Add mode"
pf_ui_tap desc "Back"
pf_ui_tap text-contains "Add mode"
pf_ui_tap desc "Back"
[[ "$(saved_modes)" == 2 ]] && pass "two modes saved" || fail "saved modes: $(saved_modes)"
n="$(active_rows)"
[[ "$n" == 1 ]] && pass "exactly one mode marked Active now" || fail "$n modes marked Active now"
"$ADB" exec-out screencap -p >"$REPO_ROOT/docs/screens/settings/modes.png"
echo "      screenshot docs/screens/settings/modes.png"
close_by_swipe

echo "== delete one, close with a swipe"
delete_mode "New mode"
[[ "$(saved_modes)" == 1 ]] && pass "the delete is kept after closing" || fail "saved modes after the delete: $(saved_modes)"

echo "== delete the last one"
delete_mode "New mode 2"
sleep 1
[[ "$(saved_modes)" == 0 ]] && pass "no modes saved" || fail "saved modes: $(saved_modes)"
[[ "$(last_mode)" == '"mode":"none"' ]] && pass "no mode active (mode.changed to none)" || fail "last mode.changed: $(last_mode)"

echo
((fails == 0)) && echo "MODES: all checks passed" || { echo "MODES: $fails check(s) failed"; exit 1; }
