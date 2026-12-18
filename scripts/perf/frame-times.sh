#!/usr/bin/env bash
# Measures the frame's frame times (task 9.3, design D14).
#
# Resets `dumpsys gfxinfo`, waits, then reads the aggregate statistics since
# the reset. Passes when the 95th percentile is 33 ms or less. Start the app
# with the effect to measure first; the script does not change the card.
#
# Usage: scripts/perf/frame-times.sh [minutes] [package]
#   minutes  defaults to 10
#   package  defaults to the release package; pass local.photoframe.debug
#            for a debug build
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

minutes="${1:-10}"
pkg="${2:-$PF_PACKAGE_RELEASE}"
limit_ms=33

[[ -n "$("$ADB" shell pidof "$pkg" | tr -d '\r')" ]] || pf_die "$pkg is not running"
"$ADB" shell dumpsys gfxinfo "$pkg" reset >/dev/null
echo "measuring $pkg for $minutes min"
sleep $((minutes * 60))
stats="$("$ADB" shell dumpsys gfxinfo "$pkg" | tr -d '\r')"

grep -E '^(Total frames rendered|Janky frames|(50|90|95|99)th percentile):' <<<"$stats"
p95="$(awk -F': *' '/^95th percentile:/ { sub("ms", "", $2); print $2; exit }' <<<"$stats")"
frames="$(awk -F': *' '/^Total frames rendered:/ { print $2; exit }' <<<"$stats")"
[[ -n "$p95" && "${frames:-0}" -gt 0 ]] || pf_die "no frames rendered since the reset"
((p95 <= limit_ms)) || pf_die "95th percentile ${p95} ms is over ${limit_ms} ms"
echo "FRAME TIMES PASS (95th percentile ${p95} ms, ${frames} frames)"
