#!/usr/bin/env bash
# Taps the on-screen element whose text is exactly <text> (case ignored), found
# with uiautomator. For device checks that drive the maintenance screen.
#
# Usage: scripts/device/tap-text.sh <text>
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

[[ $# -eq 1 ]] || pf_die "usage: $0 <text>"
"$ADB" shell uiautomator dump /sdcard/pf-ui.xml >/dev/null
ui="$("$ADB" shell cat /sdcard/pf-ui.xml)"
"$ADB" shell rm -f /sdcard/pf-ui.xml
bounds="$(tr '>' '\n' <<<"$ui" | grep -i "text=\"$1\"" | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' | head -n 1)"
[[ -n "$bounds" ]] || pf_die "no element with text '$1' on screen"
read -r x1 y1 x2 y2 <<<"$bounds"
"$ADB" shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
echo "tapped '$1'"
