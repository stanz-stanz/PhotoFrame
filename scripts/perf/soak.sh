#!/usr/bin/env bash
# Long run of the frame (task 11.3, design D14). Start the frame first, with
# its real card, modes and night period; the script changes nothing.
#
# Samples the app's memory (total PSS from dumpsys meminfo) every
# SOAK_INTERVAL_S seconds (default 600) into build/soak-<timestamp>.csv, with
# the device clock and the screen state (kiosk spec, "Long daytime run": ON
# outside the night period), then
# pulls the logs and checks:
#   - PSS at the end is no more than 10% above the sample at 1 hour;
#   - the log has no error entries;
#   - the log files total no more than 5 MB.
#
# Usage: scripts/perf/soak.sh [hours] [debug|release]   (defaults: 72, release)
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

hours="${1:-72}"
variant="${2:-release}"
[[ "$variant" == debug ]] && pkg="$PF_PACKAGE_DEBUG" || pkg="$PF_PACKAGE_RELEASE"
interval="${SOAK_INTERVAL_S:-600}"
total="${SOAK_SECONDS:-$((hours * 3600))}" # SOAK_SECONDS: short rehearsals
csv="$REPO_ROOT/build/soak-$(date '+%Y%m%d-%H%M%S').csv"
mkdir -p "$(dirname "$csv")"

pss() { "$ADB" shell dumpsys meminfo "$pkg" | tr -d '\r' | awk '/TOTAL/ { print $2; exit }'; }

[[ -n "$("$ADB" shell pidof "$pkg" | tr -d '\r')" ]] || pf_die "$pkg is not running"
echo "seconds,device_time,screen,pss_kb" >"$csv"
echo "soak: $hours h, a sample every $interval s, into $csv"
hour_pss=""
for ((elapsed = 0; elapsed <= total; elapsed += interval)); do
    value="$(pss)"
    echo "$elapsed,$("$ADB" shell date +%H:%M | tr -d '\r'),$("$ADB" shell dumpsys power | tr -d '\r' | sed -n 's/^Display Power: state=//p'),${value:-0}" >>"$csv"
    ((elapsed >= 3600)) && [[ -z "$hour_pss" ]] && hour_pss="$value"
    ((elapsed + interval <= total)) || break
    sleep "$interval"
done
end_pss="$value"

logs="$REPO_ROOT/build/soak-logs"
rm -rf "$logs"
"$REPO_ROOT/scripts/device/pull-logs.sh" "$variant" "$logs" >/dev/null
log_kb="$(du -sk "$logs" | cut -f1)"
errors="$(cat "$logs"/* | grep -c '"level":"error"' || true)"

echo "PSS at 1 h: ${hour_pss:-n/a} KB, at the end: $end_pss KB"
echo "log: $log_kb KB, $errors error entries"
fail=0
if [[ -n "$hour_pss" ]] && ((end_pss * 10 > hour_pss * 11)); then
    echo "FAIL: PSS grew more than 10% after the first hour"
    fail=1
fi
((errors == 0)) || { echo "FAIL: the log has error entries"; fail=1; }
((log_kb <= 5120)) || { echo "FAIL: the log is over 5 MB"; fail=1; }
((fail == 0)) || exit 1
echo "SOAK PASS"
