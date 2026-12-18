#!/usr/bin/env bash
# Measures indexing (task 11.1, design D14).
#
# Generates the photos, puts them in a new PhotoFrame folder on the card, then
# starts the app twice and reads durationMs from each library.indexed event:
#   - first full index: under 240 s;
#   - unchanged rescan (loading and parsing the stored index included): under 5 s.
# The folder is removed afterwards. Refuses a card that already has a
# PhotoFrame folder, so it never touches real photos.
#
# Usage: scripts/perf/index-benchmark.sh [count] [debug|release]
#   count defaults to 10000; the package to the release build.
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

count="${1:-10000}"
[[ "${2:-release}" == debug ]] && pkg="$PF_PACKAGE_DEBUG" || pkg="$PF_PACKAGE_RELEASE"
sh() { "$ADB" shell "$@" | tr -d '\r'; }

uuid="$(sh sm list-volumes public | awk '$2 == "mounted" { print $3; exit }')"
[[ -n "$uuid" ]] || pf_die "no mounted card"
frame="/storage/$uuid/PhotoFrame"
# Fail closed: only a definite "no" from the device lets the script go on.
exists="$(sh "if [ -e '$frame' ]; then echo yes; else echo no; fi")"
[[ "$exists" == no ]] || pf_die "$frame exists or could not be checked ($exists); use a card without a PhotoFrame folder"

work="$(mktemp -d)"
# shellcheck disable=SC2329 # run by the EXIT trap below
cleanup() {
    "$ADB" shell am force-stop "$pkg" || true
    [[ "$created" == yes ]] && { "$ADB" shell rm -rf "$frame" || true; }
    rm -rf "$work"
}
created=no
trap cleanup EXIT

"$REPO_ROOT/scripts/perf/make-photos" "$work/photos" "$count"
"$ADB" shell mkdir "$frame" || pf_die "could not create $frame"
created=yes
echo "pushing $count photos ($(du -sh "$work/photos" | cut -f1))"
"$ADB" push "$work/photos" "$frame/photos" >/dev/null

# New files are unknown to the stored index, so the first run reads them all.
# A device owner grants storage itself; otherwise grant it here.
sh pm grant "$pkg" android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true

# Starts the app and prints durationMs, photos and reread of the new process's
# library.indexed event (filtered by pid, so an older line can't be read).
run() {
    sh am force-stop "$pkg"
    sh am start -W -n "$pkg/local.photoframe.FrameActivity" >/dev/null
    local pid
    pid="$(sh pidof "$pkg")"
    [[ -n "$pid" ]] || pf_die "the app did not start"
    for _ in $(seq 1 600); do
        line="$(sh logcat -d --pid="$pid" -s PhotoFrame | grep '"library.indexed"' | tail -n 1 || true)"
        if [[ -n "$line" ]]; then
            sed -n 's/.*"photos":\([0-9]*\),"reread":\([0-9]*\).*"durationMs":\([0-9]*\).*/\3 \1 \2/p' <<<"$line"
            return
        fi
        sleep 1
    done
    pf_die "no library.indexed event within 600 s"
}

read -r first first_photos first_reread <<<"$(run)"
echo "first full index: ${first} ms for ${first_photos} photos (${first_reread} read)"
read -r second second_photos second_reread <<<"$(run)"
echo "unchanged rescan: ${second} ms for ${second_photos} photos (${second_reread} read)"

[[ "$first_photos" == "$count" && "$second_photos" == "$count" ]] || pf_die "expected $count photos indexed"
[[ "$first_reread" == "$count" ]] || pf_die "the first run read $first_reread photos, not all $count"
[[ "$second_reread" == 0 ]] || pf_die "the rescan read $second_reread photos, not 0"
((first < 240000)) || pf_die "first full index ${first} ms is not under 240 s"
((second < 5000)) || pf_die "unchanged rescan ${second} ms is not under 5 s"
echo "INDEX BENCHMARK PASS"
