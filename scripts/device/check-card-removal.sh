#!/usr/bin/env bash
# Removes the card during the slideshow (task 6.3).
#
# Puts a temporary PhotoFrame folder with photos and a snow mode on the card,
# starts the debug build, unmounts the card and checks that "Insert the photo
# card." is on screen within 5 seconds with the same process (no crash). Then
# mounts it again and checks that the slideshow returns. The folder is removed
# afterwards; a card that already has one is refused.
#
# Usage: scripts/device/check-card-removal.sh
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/stage.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/stage.sh"

on_screen() {
    "$ADB" shell uiautomator dump /sdcard/pf-ui.xml >/dev/null 2>&1 || return 1
    "$ADB" shell cat /sdcard/pf-ui.xml | grep -qF "text=\"$1\""
}

pf_stage_card snow 3
volume="$("$ADB" shell sm list-volumes public | tr -d '\r' | awk '$2 == "mounted" { print $1; exit }')"
remounted=no
# shellcheck disable=SC2329 # run by the EXIT trap below
finish() {
    [[ "$remounted" == yes ]] || "$ADB" shell sm mount "$volume" || true
    sleep 3
    pf_stage_cleanup
}
trap finish EXIT

pf_start_frame
sleep 6
pid="$("$ADB" shell pidof "$PF_PACKAGE_DEBUG" | tr -d '\r')"
[[ -n "$pid" ]] || pf_die "the frame is not running"

start=$(date +%s)
"$ADB" shell sm unmount "$volume"
until on_screen "Insert the photo card."; do
    (($(date +%s) - start <= 5)) || pf_die "no missing-card message within 5 s"
done
echo "ok: missing-card message after $(($(date +%s) - start)) s"
[[ "$("$ADB" shell pidof "$PF_PACKAGE_DEBUG" | tr -d '\r')" == "$pid" ]] || pf_die "the process changed: it crashed"
echo "ok: same process ($pid), no crash"

"$ADB" shell sm mount "$volume"
remounted=yes
for _ in $(seq 1 15); do
    on_screen "Insert the photo card." || break
    sleep 2
done
on_screen "Insert the photo card." && pf_die "the message is still there 30 s after the card came back"
echo "ok: slideshow back after the card came back"
echo "CARD REMOVAL PASS"
