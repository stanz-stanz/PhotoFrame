#!/usr/bin/env bash
# Fails if the app asks for any network permission (kiosk spec, "No network
# access"). The forbidden list is scripts/lib/network-permissions.txt.
#
# Usage:
#   scripts/device/check-permissions.sh                 installed release app (dumpsys package)
#   scripts/device/check-permissions.sh --apk <file>    an APK file (aapt2 dump permissions)
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

if [[ "${1:-}" == "--apk" ]]; then
    apk="${2:-}"
    [[ -f "$apk" ]] || pf_die "APK not found: $apk"
    aapt2="$(find "$SDK_DIR/build-tools" -name aapt2 -type f | sort | tail -n 1)"
    [[ -x "$aapt2" ]] || pf_die "aapt2 not found under $SDK_DIR/build-tools"
    listed="$("$aapt2" dump permissions "$apk")"
    source_name="$(basename "$apk")"
else
    listed="$("$ADB" shell dumpsys package "$PF_PACKAGE_RELEASE" | tr -d '\r')"
    grep -q "Package \[$PF_PACKAGE_RELEASE\]" <<<"$listed" || pf_die "$PF_PACKAGE_RELEASE is not installed"
    source_name="installed $PF_PACKAGE_RELEASE"
fi

found="$(grep -oFf "$REPO_ROOT/scripts/lib/network-permissions.txt" <<<"$listed" | sort -u || true)"
if [[ -n "$found" ]]; then
    echo "error: network permissions in $source_name:" >&2
    echo "$found" >&2
    exit 1
fi
echo "no network permissions in $source_name"
