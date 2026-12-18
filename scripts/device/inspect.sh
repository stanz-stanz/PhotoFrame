#!/usr/bin/env bash
# Reports the device facts task 2.1 needs, read-only: nothing on the tablet
# is changed. Output is Markdown, ready for docs/device-facts.md.
#
# Usage: scripts/device/inspect.sh [--serial <adb serial>]
# Without --serial, uses the only attached device that isn't an emulator.
# Exits 1 when any item can't be determined, so "unknown" never goes unseen.
#
# Account names are personal data, so only the count and the account types
# are printed.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

serial=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --serial) serial="${2:-}"; shift 2 ;;
        *) pf_die "unknown argument: $1 (usage: $0 [--serial <serial>])" ;;
    esac
done

if [[ -z "$serial" ]]; then
    hardware="$("$ADB" devices | awk 'NR > 1 && $1 != "" && $1 !~ /^emulator-/ {print $1}')"
    count="$(printf '%s' "$hardware" | grep -c . || true)"
    [[ "$count" == "1" ]] || pf_die "expected exactly one non-emulator device, found $count; pass --serial"
    serial="$hardware"
fi

unknown=0
sh() { "$ADB" -s "$serial" shell "$@" 2>/dev/null | tr -d '\r'; }
item() {
    # item <label> <value>: prints one fact, counting empty values as unknown.
    if [[ -z "$2" ]]; then
        echo "- **$1:** UNKNOWN"
        unknown=$((unknown + 1))
    else
        echo "- **$1:** $2"
    fi
}

auth="$("$ADB" devices | awk -v s="$serial" '$1 == s {print $2}')"
[[ "$auth" == "device" ]] || pf_die "device $serial is '${auth:-absent}', not authorised; accept the USB debugging prompt"

echo "## Device facts ($(date '+%Y-%m-%d %H:%M %Z'))"
echo
item "Model" "$(sh getprop ro.product.model)"
item "Android version" "$(sh getprop ro.build.version.release) (API $(sh getprop ro.build.version.sdk))"
item "Security patch level" "$(sh getprop ro.build.version.security_patch)"
item "Build" "$(sh getprop ro.build.display.id)"
item "adb authorisation" "$auth (serial $serial)"
item "Time zone and clock" "$(sh getprop persist.sys.timezone), device $(sh "date '+%Y-%m-%d %H:%M:%S %Z'"), Mac $(date '+%Y-%m-%d %H:%M:%S %Z')"

accounts="$(sh dumpsys account)"
account_count="$(printf '%s\n' "$accounts" | sed -n 's/^ *Accounts: \([0-9]*\).*/\1/p' | head -n 1)"
account_types="$(printf '%s\n' "$accounts" | sed -n 's/.*Account {name=[^,]*, type=\([^}]*\)}.*/\1/p' | sort -u | paste -sd, - | sed 's/,/, /g')"
item "Accounts" "${account_count:+$account_count${account_types:+ (types: $account_types)}}"

users="$(sh pm list users | sed -n 's/.*UserInfo{\([0-9]*\):[^:]*:\([0-9a-f]*\)}.*/user \1 (flags 0x\2)/p' | paste -sd, - | sed 's/,/, /g')"
item "Users" "$users"

policy="$(sh dumpsys device_policy)"
if [[ -z "$policy" ]]; then
    owner=""
else
    owner="$(printf '%s\n' "$policy" | grep -A2 -i 'Device Owner' | sed -n 's/.*admin=ComponentInfo{\([^}]*\)}.*/\1/p' | head -n 1 || true)"
    owner="${owner:-none}"
fi
item "Device owner" "$owner"
admins="$(printf '%s\n' "$policy" | sed -n 's/^    \([a-zA-Z0-9_.]*\/[a-zA-Z0-9_.$]*\):$/\1/p' | paste -sd, - | sed 's/,/, /g')"
item "Active device admins" "${admins:-none}"

volumes="$(sh sm list-volumes all | paste -sd';' - | sed 's/;/; /g')"
item "Volumes (sm)" "$volumes"
removable="$(sh mount | awk '$3 ~ /^\/mnt\/media_rw\// {print $3 " " $5}' | paste -sd, - | sed 's/,/, /g')"
item "Removable card filesystem" "${removable:-no removable card mounted}"

secure="$(sh dumpsys window policy | sed -nE 's/^ *secure=(true|false)$/\1/p' | head -n 1)"
case "$secure" in
    true) lock="secure lock screen SET (remove it before provisioning, design D7)" ;;
    false) lock="no secure lock screen" ;;
    *) lock="" ;;
esac
item "Lock screen" "$lock"

band="$(sh cat /vendor/etc/wifi/WCNSS_qcom_cfg.ini | sed -n 's/^BandCapability=\([0-9]\).*/\1/p' | head -n 1)"
case "$band" in
    0) bands="2.4 GHz and 5 GHz (BandCapability=0)" ;;
    1) bands="2.4 GHz only (BandCapability=1)" ;;
    2) bands="5 GHz only (BandCapability=2)" ;;
    *) bands="" ;;
esac
item "Wi-Fi bands" "$bands"

if [[ "$unknown" -gt 0 ]]; then
    echo
    echo "error: $unknown item(s) unknown" >&2
    exit 1
fi
