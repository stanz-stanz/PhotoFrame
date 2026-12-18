#!/usr/bin/env bash
# Creates (once) and starts the API 27 test emulator, then waits for boot (task 2.5).
#
# Usage: scripts/dev/emulator.sh [--headless] [--recreate]
#   --headless   run without a window (for automated test runs)
#   --recreate   delete and recreate the virtual device first

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

AVD_NAME="photoframe-api27"
SYSTEM_IMAGE="system-images;android-27;default;arm64-v8a"
SDCARD_SIZE="512M"
BOOT_TIMEOUT_SECONDS=300

headless=false
recreate=false
for arg in "$@"; do
    case "$arg" in
        --headless) headless=true ;;
        --recreate) recreate=true ;;
        *) pf_die "unknown argument: $arg" ;;
    esac
done

[[ -x "$EMULATOR" ]] || pf_die "emulator not installed; run: sdkmanager emulator \"$SYSTEM_IMAGE\""
AVDMANAGER="$SDK_DIR/cmdline-tools/latest/bin/avdmanager"
[[ -x "$AVDMANAGER" ]] || pf_die "avdmanager not found at $AVDMANAGER"

avd_dir="$HOME/.android/avd/$AVD_NAME.avd"

if $recreate && [[ -d "$avd_dir" ]]; then
    "$AVDMANAGER" delete avd -n "$AVD_NAME"
fi

if [[ ! -d "$avd_dir" ]]; then
    echo "Creating virtual device $AVD_NAME"
    echo "no" | "$AVDMANAGER" create avd -n "$AVD_NAME" -k "$SYSTEM_IMAGE" -c "$SDCARD_SIZE" --force
    # Match the reference tablet screen: 1280x800 landscape at 160 dpi.
    {
        echo "hw.lcd.width=1280"
        echo "hw.lcd.height=800"
        echo "hw.lcd.density=160"
        echo "hw.initialOrientation=landscape"
        echo "hw.keyboard=yes"
        echo "hw.ramSize=2048"
    } >> "$avd_dir/config.ini"
fi

"$ADB" start-server >/dev/null

if "$ADB" devices | grep -q '^emulator-'; then
    echo "An emulator is already running"
else
    args=(-avd "$AVD_NAME" -no-snapshot-save -no-boot-anim -netdelay none -netspeed full)
    if $headless; then
        args+=(-no-window -no-audio)
    fi
    log="$REPO_ROOT/build/emulator.log"
    mkdir -p "$(dirname "$log")"
    nohup "$EMULATOR" "${args[@]}" >"$log" 2>&1 &
    echo "Emulator starting (log: $log)"
fi

echo "Waiting for boot (up to ${BOOT_TIMEOUT_SECONDS}s)"
deadline=$((SECONDS + BOOT_TIMEOUT_SECONDS))
until [[ "$("$ADB" -e shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; do
    if ((SECONDS > deadline)); then
        pf_die "emulator did not finish booting within ${BOOT_TIMEOUT_SECONDS}s"
    fi
    sleep 3
done

echo "Booted: $("$ADB" -e shell getprop ro.build.version.release | tr -d '\r') (API $("$ADB" -e shell getprop ro.build.version.sdk | tr -d '\r'))"

# The AVD's own sdcard.img can't be formatted as portable storage on this
# image, so use Android's simulated removable disk instead. It mounts as a
# public volume at /storage/<UUID>, like a real microSD card.
public_volume() {
    "$ADB" -e shell sm list-volumes public 2>/dev/null | tr -d '\r' | awk '$2 == "mounted" {print $1; exit}'
}

if [[ -z "$(public_volume)" ]]; then
    echo "Preparing the simulated removable card"
    "$ADB" -e shell sm set-virtual-disk true
    virtual_disk=""
    for _ in $(seq 1 20); do
        virtual_disk="$("$ADB" -e shell sm list-disks 2>/dev/null | tr -d '\r' | grep '^disk:7,' | head -n 1 || true)"
        [[ -n "$virtual_disk" ]] && break
        sleep 1
    done
    [[ -n "$virtual_disk" ]] || pf_die "simulated disk did not appear"
    "$ADB" -e shell sm partition "$virtual_disk" public
    for _ in $(seq 1 30); do
        [[ -n "$(public_volume)" ]] && break
        sleep 1
    done
fi

volume="$(public_volume)"
[[ -n "$volume" ]] || pf_die "no removable card is mounted on the emulator"
echo "Removable card: $volume"
