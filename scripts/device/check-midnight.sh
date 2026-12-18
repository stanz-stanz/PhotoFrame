#!/usr/bin/env bash
# Checks that a mode starts at midnight without a restart (task 7.3).
#
# Puts a frame.json with a one-day mode "midnight-check" (two days from now)
# on the card, shifts the debug build's clock to 23:59:50 the day before,
# and waits for the mode.changed event. The card's own frame.json is put back
# afterwards. Needs the debug build installed and the card mounted.
#
# Usage: scripts/device/check-midnight.sh
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

pkg="$PF_PACKAGE_DEBUG"
uuid="$("$ADB" shell sm list-volumes public | tr -d '\r' | awk '$2 == "mounted" { print $3; exit }')"
[[ -n "$uuid" ]] || pf_die "no mounted card"
config="/storage/$uuid/PhotoFrame/frame.json"
backup="$config.before-midnight-check"

mode_date="$(date -v+2d '+%m-%d')"
shift_to="$(date -v+1d '+%Y-%m-%d')T23:59:50"
work="$(mktemp -d)"
cat >"$work/frame.json" <<EOF
{
  "schemaVersion": 1,
  "intervalSeconds": 5,
  "modes": [{ "name": "midnight-check", "date": "$mode_date", "effect": "none" }]
}
EOF

# shellcheck disable=SC2329 # run by the EXIT trap below
restore() {
    "$ADB" shell am broadcast -a "$pkg.SHIFT_CLOCK" -p "$pkg" >/dev/null || true
    if [[ "$("$ADB" shell "[ -f '$backup' ] && echo yes" | tr -d '\r')" == yes ]]; then
        "$ADB" shell mv "$backup" "$config"
    else
        "$ADB" shell rm -f "$config"
    fi
    rm -rf "$work"
}
trap restore EXIT

"$ADB" shell "[ -f '$config' ] && cp '$config' '$backup'" || true
"$ADB" push "$work/frame.json" "$config" >/dev/null
"$ADB" shell pm grant "$pkg" android.permission.READ_EXTERNAL_STORAGE
"$ADB" shell am force-stop "$pkg"
"$ADB" logcat -c
"$ADB" shell am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
sleep 3
pid_start="$("$ADB" shell pidof "$pkg" | tr -d "\r")"
[[ -n "$pid_start" ]] || pf_die "the app did not start"
"$ADB" shell am broadcast -a "$pkg.SHIFT_CLOCK" -p "$pkg" --es to "$shift_to" >/dev/null
echo "clock shifted to $shift_to; mode date $mode_date"

for _ in $(seq 1 30); do
    sleep 1
    line="$("$ADB" logcat -d -s PhotoFrame | grep '"mode.changed"' | grep '"midnight-check"' || true)"
    if [[ -n "$line" ]]; then
        pid_now="$("$ADB" shell pidof "$pkg" | tr -d "\r")"
        echo "$line"
        [[ "$pid_now" == "$pid_start" ]] || pf_die "the app restarted (pid $pid_start, now $pid_now)"
        echo "MIDNIGHT PASS (mode started without a restart, pid $pid_now)"
        exit 0
    fi
done
"$ADB" logcat -d -s PhotoFrame | tail -n 20
pf_die "no mode.changed to midnight-check within 30 s"
