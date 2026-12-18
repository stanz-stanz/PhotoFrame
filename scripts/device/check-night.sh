#!/usr/bin/env bash
# Checks the night period on a provisioned device (task 10.2, design D8).
#
# Puts a PhotoFrame folder with two generated photos and a frame.json whose
# night starts at the next full minute (at least 40 s away) and lasts 2
# minutes on the card, then reports the screen state from dumpsys power:
# OFF during the night, ON after it. Then part 2 (below) starts the frame
# inside a night. About 12 minutes in all. The folder is removed afterwards.
# Refuses a card that already has a PhotoFrame folder, so it never touches
# real photos. Needs ffmpeg and a provisioned build (scripts/device/provision.sh).
#
# Usage: scripts/device/check-night.sh [debug|release]   (default: release)
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

command -v ffmpeg >/dev/null || pf_die "ffmpeg not found (install ffmpeg)"
[[ "${1:-release}" == debug ]] && pkg="$PF_PACKAGE_DEBUG" || pkg="$PF_PACKAGE_RELEASE"
sh() { "$ADB" shell "$@" | tr -d '\r'; }
screen() { sh dumpsys power | sed -n 's/^Display Power: state=//p'; }

sh dumpsys device_policy | grep -A3 'Device Owner' | grep -q "package=$pkg" || pf_die "$pkg is not device owner"
uuid="$(sh sm list-volumes public | awk '$2 == "mounted" { print $3; exit }')"
[[ -n "$uuid" ]] || pf_die "no mounted card"
frame="/storage/$uuid/PhotoFrame"
# Fail closed: only a definite "no" from the device lets the script go on.
exists="$(sh "if [ -e '$frame' ]; then echo yes; else echo no; fi")"
[[ "$exists" == no ]] || pf_die "$frame exists or could not be checked ($exists); use a card without a PhotoFrame folder"

zone="$(sh getprop persist.sys.timezone)"
now="$(sh date +%s)"
start=$(((now / 60 + 1) * 60))
((start - now >= 40)) || start=$((start + 60))
end=$((start + 120))
hhmm() { TZ="$zone" date -r "$1" '+%H:%M'; }

work="$(mktemp -d)"
cat >"$work/frame.json" <<EOF
{
  "schemaVersion": 1,
  "intervalSeconds": 5,
  "night": { "start": "$(hhmm "$start")", "end": "$(hhmm "$end")" }
}
EOF
for color in red blue; do
    ffmpeg -loglevel error -f lavfi -i "color=$color:s=1600x1000" -frames:v 1 "$work/$color.jpg"
done

# shellcheck disable=SC2329 # run by the EXIT trap below
cleanup() {
    [[ "$created" == yes ]] && { "$ADB" shell rm -rf "$frame" || true; }
    rm -rf "$work"
}
created=no
trap cleanup EXIT

"$ADB" shell mkdir "$frame" || pf_die "could not create $frame"
created=yes
"$ADB" shell mkdir "$frame/photos"
"$ADB" push "$work/frame.json" "$frame/frame.json" >/dev/null 2>&1
"$ADB" push "$work/red.jpg" "$work/blue.jpg" "$frame/photos/" >/dev/null 2>&1
sh input keyevent KEYCODE_WAKEUP
sh am force-stop "$pkg"
sh am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
echo "night $(hhmm "$start")-$(hhmm "$end") ($zone); screen now $(screen)"

wait_until() { while (($(sh date +%s) < $1)); do sleep 5; done; }
wait_until $((start + 15))
off="$(screen)"
echo "during the night: screen $off"
wait_until $((end + 20))
on="$(screen)"
echo "after the night: screen $on"
sh logcat -d -s PhotoFrame | grep -E '"night\.(started|ended)"' || true

[[ "$off" == OFF ]] || pf_die "the screen was not off during the night"
[[ "$on" == ON ]] || pf_die "the screen was not on after the night"
echo "NIGHT PASS (part 1: a night that starts while the frame runs)"

# Part 2 (kiosk spec, "Started during the night" and "Someone wakes the frame
# at night"; overlay-effects spec, "Night schedule"): the frame starts inside a
# night that began a minute ago, with snow active. The screen goes off and the
# effect renders no frames; the power button shows the frame for 5 minutes;
# the screen comes on again at the end of the night. About 8 minutes.
frames() { sh dumpsys gfxinfo "$pkg" | sed -n 's/^Total frames rendered: //p'; }
now="$(sh date +%s)"
start=$(((now / 60 - 1) * 60))
end=$((start + 9 * 60))
cat >"$work/frame.json" <<EOF2
{
  "schemaVersion": 1,
  "intervalSeconds": 5,
  "night": { "start": "$(hhmm "$start")", "end": "$(hhmm "$end")" },
  "modes": [{ "name": "night-snow", "date": "$(TZ="$zone" date -r "$now" '+%m-%d')", "effect": "snow", "intensity": "high" }]
}
EOF2
"$ADB" push "$work/frame.json" "$frame/frame.json" >/dev/null 2>&1
sh input keyevent KEYCODE_WAKEUP
sh am force-stop "$pkg"
sh logcat -c
sh am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
echo "night $(hhmm "$start")-$(hhmm "$end") ($zone), started inside it"
sleep 20
started_off="$(screen)"
echo "started during the night: screen $started_off"
f1="$(frames)"
sleep 20
f2="$(frames)"
echo "frames rendered while off: $((f2 - f1))"
sh input keyevent KEYCODE_POWER
woke=$(sh date +%s)
sleep 5
awake="$(screen)"
f3="$(frames)"
sleep 5
f4="$(frames)"
echo "after the power button: screen $awake, $((f4 - f3)) frames in 5 s"
wait_until $((woke + 4 * 60 + 40))
still="$(screen)"
echo "4 min 40 s after waking: screen $still"
wait_until $((woke + 5 * 60 + 20))
again="$(screen)"
echo "5 min 20 s after waking: screen $again"
wait_until $((end + 20))
morning="$(screen)"
echo "after the night: screen $morning"
sh logcat -d -s PhotoFrame | grep -E '"night\.(started|ended)"' || true

[[ "$started_off" == OFF ]] || pf_die "the screen was not off when the frame started during the night"
(((f2 - f1) == 0)) || pf_die "the effect rendered $((f2 - f1)) frames with the screen off"
[[ "$awake" == ON && $((f4 - f3)) -gt 0 ]] || pf_die "the power button did not show the animated frame"
[[ "$still" == ON ]] || pf_die "the screen went off before 5 minutes"
[[ "$again" == OFF ]] || pf_die "the screen was not off again after 5 minutes"
[[ "$morning" == ON ]] || pf_die "the screen was not on at the end of the night"
echo "NIGHT PASS (part 2: started at night, woken at night, effect stopped)"
