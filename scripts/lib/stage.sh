#!/usr/bin/env bash
# Shared by device checks that need photos and a mode on the card. Source
# after env.sh. Never touches real photos: refuses a card that already has a
# PhotoFrame folder, and removes only the folder it created, on exit.
# Needs ffmpeg and the debug build installed.

# pf_stage_folder: creates an empty PhotoFrame/photos folder on the mounted
# card. Sets PF_STAGE_FRAME, PF_STAGE_UUID and PF_STAGE_VOLUME (for sm mount).
pf_stage_folder() {
    local exists
    command -v ffmpeg >/dev/null || pf_die "ffmpeg not found (install ffmpeg)"
    read -r PF_STAGE_VOLUME _ PF_STAGE_UUID < <("$ADB" shell sm list-volumes public | tr -d '\r' | awk '$2 == "mounted" { print; exit }')
    [[ -n "${PF_STAGE_UUID:-}" ]] || pf_die "no mounted card"
    PF_STAGE_FRAME="/storage/$PF_STAGE_UUID/PhotoFrame"
    # Fail closed: only a definite "no" from the device lets the script go on.
    exists="$("$ADB" shell "if [ -e '$PF_STAGE_FRAME' ]; then echo yes; else echo no; fi" | tr -d '\r')"
    [[ "$exists" == no ]] || pf_die "$PF_STAGE_FRAME exists or could not be checked ($exists); use a card without a PhotoFrame folder"

    pf_stage_work="$(mktemp -d)"
    pf_stage_created=no
    trap pf_stage_cleanup EXIT
    "$ADB" shell mkdir "$PF_STAGE_FRAME" || pf_die "could not create $PF_STAGE_FRAME"
    pf_stage_created=yes
    "$ADB" shell mkdir "$PF_STAGE_FRAME/photos"
    # A device owner already holds it as a fixed grant, and pm grant then fails.
    "$ADB" shell pm grant "$PF_PACKAGE_DEBUG" android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true
}

# pf_stage_json <text>: writes <text> as PhotoFrame/frame.json.
pf_stage_json() {
    printf '%s\n' "$1" >"$pf_stage_work/frame.json"
    "$ADB" push "$pf_stage_work/frame.json" "$PF_STAGE_FRAME/frame.json" >/dev/null 2>&1
}

# pf_stage_photo <name> <rrggbb>: a 1600x1000 photo of one colour in photos/.
pf_stage_photo() {
    ffmpeg -loglevel error -y -f lavfi -i "color=c=0x$2:s=1600x1000" -frames:v 1 "$pf_stage_work/$1"
    "$ADB" push "$pf_stage_work/$1" "$PF_STAGE_FRAME/photos/$1" >/dev/null 2>&1
}

# pf_stage_file <local file> <name>: copies a file into photos/ as <name>.
pf_stage_file() {
    "$ADB" push "$1" "$PF_STAGE_FRAME/photos/$2" >/dev/null 2>&1
}

# pf_stage_clear: empties photos/ and removes frame.json.
pf_stage_clear() {
    "$ADB" shell "rm -f '$PF_STAGE_FRAME'/photos/* '$PF_STAGE_FRAME/frame.json'"
}

# pf_stage_card <effect> <photos>: a folder with a frame.json whose mode
# "stage-check" is active today with <effect> at high intensity, and <photos>
# generated photos of different colours.
pf_stage_card() {
    local effect="$1" count="$2" i
    pf_stage_folder
    pf_stage_json "{ \"schemaVersion\": 1, \"modes\": [{ \"name\": \"stage-check\", \"date\": \"$(date '+%m-%d')\",
  \"effect\": \"$effect\", \"intensity\": \"high\", \"caption\": \"Stage check\" }] }"
    for ((i = 1; i <= count; i++)); do
        pf_stage_photo "p$i.jpg" "$(printf '%02x' $((i * 37 % 200 + 30)))6080"
    done
}

# shellcheck disable=SC2329 # run by the EXIT trap set above
pf_stage_cleanup() {
    "$ADB" shell am force-stop "$PF_PACKAGE_DEBUG" || true
    [[ "${pf_stage_created:-no}" == yes ]] && { "$ADB" shell rm -rf "$PF_STAGE_FRAME" || true; }
    rm -rf "${pf_stage_work:-/nonexistent}"
}

# pf_start_frame: starts the debug build fresh, with a clean logcat.
pf_start_frame() {
    "$ADB" shell am force-stop "$PF_PACKAGE_DEBUG"
    "$ADB" logcat -c
    "$ADB" shell am start -W -n "$PF_PACKAGE_DEBUG/local.photoframe.FrameActivity" >/dev/null
}

# pf_remount: unmounts and mounts the card again, as if it were re-inserted.
pf_remount() {
    "$ADB" shell sm unmount "$PF_STAGE_VOLUME"
    sleep 2
    "$ADB" shell sm mount "$PF_STAGE_VOLUME"
}
