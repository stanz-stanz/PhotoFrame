#!/usr/bin/env bash
# The full quality gate (task 3.3, design D13).
#
#   1. ./gradlew check: unit tests, Android Lint, ktlint and the ASCII source check,
#      then no network permissions in the release APK (task 10.4).
#   2. When exactly one device or emulator is attached: every :core suite and
#      the :app instrumented tests on it (connectedDebugAndroidTest).
#
# Usage: scripts/dev/check.sh [--no-device]

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

run_device=true
for arg in "$@"; do
    case "$arg" in
        --no-device) run_device=false ;;
        *) pf_die "unknown argument: $arg" ;;
    esac
done

cd "$REPO_ROOT"
echo "== ./gradlew check"
./gradlew check --console=plain

echo "== no network permissions in the release APK (kiosk spec)"
./gradlew :app:assembleRelease -Pphotoframe.allowUnsigned --console=plain -q
release_apk="$(find "$REPO_ROOT/app/build/outputs/apk/release" -name '*.apk' | head -n 1)"
"$REPO_ROOT/scripts/device/check-permissions.sh" --apk "$release_apk"

echo "== no clock-shift receiver in the release APK (design D10)"
aapt2="$(find "$SDK_DIR/build-tools" -name aapt2 -type f | sort | tail -n 1)"
if "$aapt2" dump xmltree --file AndroidManifest.xml "$release_apk" | grep -q 'ClockShiftReceiver'; then
    pf_die "the release APK contains the debug clock-shift receiver"
fi
echo "no clock-shift receiver in $(basename "$release_apk")"

if ! $run_device; then
    echo "== device tests skipped (--no-device)"
    exit 0
fi

"$ADB" start-server >/dev/null
devices="$("$ADB" devices | awk 'NR > 1 && $2 == "device" {print $1}')"
# ANDROID_SERIAL picks one of several devices; adb and Gradle both honour it.
[[ -n "${ANDROID_SERIAL:-}" ]] && devices="$ANDROID_SERIAL"
count="$(printf '%s\n' "$devices" | grep -c . || true)"
if [[ "$count" -eq 0 ]]; then
    echo "== no device or emulator attached: device tests NOT run"
    echo "   start one with scripts/dev/emulator.sh, or pass --no-device to make this explicit"
    exit 2
fi
if [[ "$count" -gt 1 ]]; then
    pf_die "more than one device attached ($devices); attach only one"
fi

echo "== connectedDebugAndroidTest on $devices"
# The test runner installs without replacing, so a debug build left by
# install.sh makes it install nothing, run zero tests and still report
# BUILD SUCCESSFUL. Remove both debug packages first; test-summary.sh below
# also fails on an empty run.
for package in "$PF_PACKAGE_DEBUG" "$PF_PACKAGE_DEBUG.test"; do
    "$ADB" uninstall "$package" >/dev/null 2>&1 || true
done
rm -rf "$REPO_ROOT/app/build/outputs/androidTest-results/connected"
./gradlew connectedDebugAndroidTest --console=plain
"$REPO_ROOT/scripts/dev/test-summary.sh"
