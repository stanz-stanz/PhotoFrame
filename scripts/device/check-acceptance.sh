#!/usr/bin/env bash
# Collects on-screen evidence for spec scenarios that unit and instrumented
# tests can't see (task 11.4): timing, crossfade, messages, notices, the
# maintenance screen, logging of broken photos, effects moving, and touches.
#
# Runs the debug build, not provisioned, on a card without a PhotoFrame
# folder (the emulator's), through a temporary folder that is removed on exit.
# Screenshots go to docs/screens/acceptance/. Takes about 8 minutes.
#
# Usage: scripts/device/check-acceptance.sh
# Set ANDROID_SERIAL when more than one device is attached.

# "cond && pass ... || fail ..." is safe here: pass and fail always succeed.
# shellcheck disable=SC2015

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/stage.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/stage.sh"

pkg="$PF_PACKAGE_DEBUG"
pixels="$REPO_ROOT/scripts/device/pixels.py"
shots="$REPO_ROOT/docs/screens/acceptance"
mkdir -p "$shots"
fails=0
pass() { echo "PASS  $*"; }
fail() { echo "FAIL  $*"; fails=$((fails + 1)); }
raw() { "$ADB" exec-out screencap >"$1"; }
shot() { "$ADB" exec-out screencap -p >"$shots/$1.png"; echo "      screenshot docs/screens/acceptance/$1.png"; }
ui() {
    "$ADB" shell uiautomator dump /sdcard/pf-ui.xml >/dev/null 2>&1 || true
    "$ADB" shell cat /sdcard/pf-ui.xml | tr '>' '\n' | sed -n 's/.* text="\([^"]*\)".*/\1/p' | grep -v '^$' || true
}
log() { "$ADB" logcat -d -s PhotoFrame | tr -d '\r'; }
frame_focused() { "$ADB" shell dumpsys window | grep -m1 mCurrentFocus | grep -q "$pkg/local.photoframe.FrameActivity"; }
# colour <file>: "red", "blue", "green", "black", or "mix" for anything else.
colour() {
    local r g b
    read -r r g b < <(python3 "$pixels" centre "$1")
    if ((r > 200 && g < 50 && b < 50)); then echo red
    elif ((b > 200 && r < 50 && g < 50)); then echo blue
    elif ((g > 200 && r < 50 && b < 50)); then echo green
    elif ((r < 30 && g < 30 && b < 30)); then echo black
    else echo mix; fi
}
# watch <seconds>: samples the centre colour; prints "<elapsed ms> <colour>" lines.
watch() {
    local until t0
    until=$(($(date +%s) + $1))
    t0=$(ms)
    while (($(date +%s) < until)); do
        raw "$pf_stage_work/s.raw"
        echo "$(($(ms) - t0)) $(colour "$pf_stage_work/s.raw")"
    done
}
# intervals <samples>: seconds between colour changes from red/blue to the other.
intervals() {
    awk '$2 == "red" || $2 == "blue" { if (last != "" && $2 != last) { if (t != "") printf "%d ", ($1 - t) / 1000; t = $1 } last = $2 }' <<<"$1"
}
ms() { echo $((${EPOCHREALTIME/./} / 1000)); }
within() { (($1 >= $2 - 3 && $1 <= $2 + 3)); }

pf_stage_folder
pf_stage_photo red.jpg ff0000
pf_stage_photo blue.jpg 0000ff
cp "$pf_stage_work/red.jpg" "$pf_stage_work/good.jpg"

echo "== slideshow: default interval, crossfade (no frame.json)"
pf_start_frame
samples="$(watch 100)"
gaps="$(intervals "$samples")"
echo "      seconds between changes: $gaps"
ok=yes
for g in $gaps; do within "$g" 30 || ok=no; done
[[ -n "$gaps" && "$ok" == yes ]] && pass "default interval: each photo stays about 30 s ($gaps)" || fail "default interval ($gaps)"
grep -q ' mix$' <<<"$samples" && pass "crossfade: blended frames seen between photos" || fail "crossfade: no blended frame seen"
grep -q ' black$' <<<"$samples" && fail "a black frame was seen" || pass "no blank frame in $(wc -l <<<"$samples" | tr -d ' ') samples"

echo "== frame-config: valid file applied (intervalSeconds 20)"
pf_stage_json '{ "schemaVersion": 1, "intervalSeconds": 20 }'
pf_start_frame
gaps="$(intervals "$(watch 70)")"
echo "      seconds between changes: $gaps"
ok=yes
for g in $gaps; do within "$g" 20 || ok=no; done
[[ -n "$gaps" && "$ok" == yes ]] && pass "intervalSeconds 20 applied ($gaps)" || fail "intervalSeconds 20 ($gaps)"

echo "== frame-config: invalid file does not stop the frame; problems readable"
pf_stage_json '{ "schemaVersion": 1, "intervalSeconds": 1, "night": { "start": "25:00", "end": "07:00" } }'
pf_start_frame
sleep 6
raw "$pf_stage_work/s.raw"
c="$(colour "$pf_stage_work/s.raw")"
texts="$(ui)"
[[ "$c" == red || "$c" == blue ]] && grep -q "frame.json has errors" <<<"$texts" &&
    pass "photos shown ($c) with the notice: $(grep "frame.json has errors" <<<"$texts")" || fail "invalid file: colour $c, texts: $texts"
shot config-invalid-notice
rejected="$(log | grep '"config.rejected"' | tail -n 1 || true)"
[[ "$(grep -o '"problems":\[[^]]*\]' <<<"$rejected" | grep -o '","' | wc -l | tr -d ' ')" == 1 ]] &&
    pass "config.rejected lists both problems: $(grep -o '"problems":\[[^]]*\]' <<<"$rejected")" || fail "config.rejected: $rejected"
"$ADB" shell input swipe 20 20 21 21 6000
sleep 1
texts="$(ui)"
grep -q "intervalSeconds" <<<"$texts" && grep -q "night" <<<"$texts" &&
    pass "maintenance screen lists the problems" || fail "maintenance problems: $texts"
grep -q "Device owner: no - kiosk features are unavailable" <<<"$texts" &&
    pass "not provisioned: maintenance says kiosk features are unavailable" || fail "not provisioned text missing"
shot maintenance-problems
"$REPO_ROOT/scripts/device/tap-text.sh" "Back to the frame" >/dev/null

echo "== frame-config: corrected file clears the notice after re-inserting the card"
pf_stage_json '{ "schemaVersion": 1, "intervalSeconds": 20 }'
pf_remount
sleep 8
texts="$(ui)"
raw "$pf_stage_work/s.raw"
c="$(colour "$pf_stage_work/s.raw")"
! grep -q "frame.json has errors" <<<"$texts" && [[ "$c" == red || "$c" == blue ]] &&
    pass "notice gone, photos shown ($c)" || fail "corrected file: colour $c, texts: $texts"
shot config-corrected

echo "== photo-library and diagnostics: corrupt XMP and an undecodable photo"
python3 "$REPO_ROOT/scripts/device/bad_photos.py" "$pf_stage_work/good.jpg" "$pf_stage_work"
pf_stage_file "$pf_stage_work/bad-xmp.jpg" bad-xmp.jpg
pf_stage_file "$pf_stage_work/garbage.jpg" garbage.jpg
pf_start_frame
sleep 70
entries="$(log | grep '"photo.unreadable"' || true)"
xmp="$(grep '"bad-xmp.jpg"' <<<"$entries" | head -n 1 || true)"
[[ -n "$xmp" ]] && pass "corrupt XMP logged: $xmp" || fail "no photo.unreadable for bad-xmp.jpg"
garbage="$(grep '"garbage.jpg"' <<<"$entries" | grep '"reason"' | head -n 1 || true)"
[[ -n "$garbage" ]] && pass "undecodable photo logged with path and error: $garbage" || fail "no photo.unreadable for garbage.jpg"
grep -q '"keywords"' <<<"$entries" && fail "a photo.unreadable entry has keywords" || pass "no keywords in photo.unreadable entries"
idx="$(log | grep '"library.indexed"' | tail -n 1 || true)"
[[ -n "$idx" ]] && pass "bad-xmp.jpg still indexed: $(grep -o '"photos":[0-9]*' <<<"$idx") photos" || fail "no library.indexed"

echo "== slideshow: a selection of one photo; ordinary touches"
pf_stage_clear
pf_stage_photo green.jpg 00ff00
pf_start_frame
sleep 5
"$ADB" shell input tap 640 400
"$ADB" shell input swipe 200 400 1000 400 300
"$ADB" shell input swipe 640 700 640 100 300
sleep 1
texts="$(ui)"
frame_focused && [[ -z "$texts" ]] && pass "taps and swipes: frame still focused, nothing opened" || fail "touches: texts: $texts"
samples="$(watch 70)"
grep -qv ' green$' <<<"$samples" && fail "one photo: colours seen: $(cut -d' ' -f2 <<<"$samples" | sort -u | tr '\n' ' ')" ||
    pass "one photo stayed on screen for 70 s"
texts="$(ui)"
[[ -z "$texts" ]] && pass "no message or error on screen" || fail "one photo: texts: $texts"
shot one-photo

echo "== photo-library: folder without photos"
pf_stage_clear
pf_remount
sleep 8
texts="$(ui)"
grep -q "No photos found" <<<"$texts" && grep -q "PhotoFrame/photos" <<<"$texts" &&
    pass "message: $(grep "No photos found" <<<"$texts")" || fail "no-photos message: $texts"
shot no-photos

echo "== overlay-effects: snow moves, new flakes at the top, and keeps going through a crossfade"
pf_stage_photo dark1.jpg 101828
pf_stage_photo dark2.jpg 281810
pf_stage_json "{ \"schemaVersion\": 1, \"intervalSeconds\": 5, \"modes\": [{ \"name\": \"snow-check\", \"date\": \"$(date '+%m-%d')\", \"effect\": \"snow\", \"intensity\": \"high\" }] }"
pf_start_frame
sleep 6
counts=""
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    raw "$pf_stage_work/e$i.raw"
    counts+="$(python3 "$pixels" bright "$pf_stage_work/e$i.raw") "
done
moved="$(python3 "$pixels" diff "$pf_stage_work/e1.raw" "$pf_stage_work/e2.raw")"
echo "      near-white pixels in 12 shots over 2 photo changes: $counts"
((moved > 0)) && pass "snow moves between shots ($moved pixels changed)" || fail "snow did not move"
read -r top _ < <(python3 "$pixels" off "$pf_stage_work/e12.raw" 16 24 40)
((top > 0)) && pass "flakes in the top third after several seconds ($top pixels)" || fail "no flakes at the top"
min=$(tr ' ' '\n' <<<"$counts" | grep . | sort -n | head -n 1)
max=$(tr ' ' '\n' <<<"$counts" | grep . | sort -n | tail -n 1)
((min > 0 && min * 2 >= max)) && pass "snow stays steady through the crossfades (min $min, max $max)" ||
    fail "snow count jumped (min $min, max $max)"
shot snow-moving

echo "== overlay-effects: confetti"
pf_stage_json "{ \"schemaVersion\": 1, \"modes\": [{ \"name\": \"confetti-check\", \"date\": \"$(date '+%m-%d')\", \"effect\": \"confetti\", \"intensity\": \"high\" }] }"
pf_start_frame
sleep 6
raw "$pf_stage_work/c1.raw"
sleep 0.5
raw "$pf_stage_work/c2.raw"
moved="$(python3 "$pixels" diff "$pf_stage_work/c1.raw" "$pf_stage_work/c2.raw")"
((moved > 0)) && pass "confetti moves between shots ($moved pixels changed)" || fail "confetti did not move"
shot confetti-moving

echo
((fails == 0)) && echo "ACCEPTANCE PASS" || { echo "ACCEPTANCE: $fails failed"; exit 1; }
