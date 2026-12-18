#!/usr/bin/env bash
# Screenshots the mode caption on a very light and a very dark photo (task 8.3).
#
# Puts a PhotoFrame folder with one generated photo and a frame.json whose
# mode is active today on the card, starts the debug build, and saves a
# screenshot per photo to docs/screens/. The folder is removed afterwards.
# Refuses a card that already has a PhotoFrame folder, so it never touches
# real photos. Needs the debug build installed, the card mounted and ffmpeg.
#
# Usage: scripts/device/check-caption.sh [snow|confetti]
# With an effect, the screenshots also show it at high intensity, named
# caption-<photo>-<effect>.png. Snow uses "Merry Christmas" in the handwriting font.
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

command -v ffmpeg >/dev/null || pf_die "ffmpeg not found (install ffmpeg)"
pkg="$PF_PACKAGE_DEBUG"
effect="${1:-none}"
# Snow is the holiday look: a holiday greeting in the handwriting font.
if [[ "$effect" == snow ]]; then caption="Merry Christmas"; font=cursive; else caption="Happy birthday, Sam"; font=sans; fi
suffix="${1:+-$1}"
uuid="$("$ADB" shell sm list-volumes public | tr -d '\r' | awk '$2 == "mounted" { print $3; exit }')"
[[ -n "$uuid" ]] || pf_die "no mounted card"
frame="/storage/$uuid/PhotoFrame"
# Fail closed: only a definite "no" from the device lets the script go on.
exists="$("$ADB" shell "if [ -e '$frame' ]; then echo yes; else echo no; fi" | tr -d '\r')"
[[ "$exists" == no ]] || pf_die "$frame exists or could not be checked ($exists); use a card without a PhotoFrame folder"

screens="$REPO_ROOT/docs/screens"
mkdir -p "$screens"
work="$(mktemp -d)"
cat >"$work/frame.json" <<EOF
{
  "schemaVersion": 1,
  "captionStyle": { "font": "$font" },
  "modes": [{ "name": "caption-check", "date": "$(date '+%m-%d')", "effect": "$effect", "intensity": "high",
              "caption": "$caption" }]
}
EOF

# shellcheck disable=SC2329 # run by the EXIT trap below
cleanup() {
    "$ADB" shell am force-stop "$pkg" || true
    [[ "$created" == yes ]] && { "$ADB" shell rm -rf "$frame" || true; }
    rm -rf "$work"
}
created=no
trap cleanup EXIT

"$ADB" shell mkdir "$frame" || pf_die "could not create $frame"
created=yes
"$ADB" shell mkdir "$frame/photos"
"$ADB" push "$work/frame.json" "$frame/frame.json" >/dev/null
"$ADB" shell pm grant "$pkg" android.permission.READ_EXTERNAL_STORAGE

for name in light:white dark:black; do
    label="${name%%:*}"
    ffmpeg -loglevel error -f lavfi -i "color=${name#*:}:s=1600x1000" -frames:v 1 "$work/$label.jpg"
    "$ADB" shell rm -f "$frame/photos/*.jpg"
    "$ADB" push "$work/$label.jpg" "$frame/photos/$label.jpg" >/dev/null
    "$ADB" shell am force-stop "$pkg"
    "$ADB" logcat -c
    "$ADB" shell am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
    sleep 5
    "$ADB" logcat -d -s PhotoFrame | grep -q '"caption-check"' ||
        pf_die "mode caption-check not active on $label"
    "$ADB" exec-out screencap -p >"$screens/caption-$label$suffix.png"
    echo "saved docs/screens/caption-$label$suffix.png"
done
echo "CAPTION DONE: check both screenshots by eye"
