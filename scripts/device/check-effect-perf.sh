#!/usr/bin/env bash
# Frame times with an effect at high intensity (task 9.3, design D14).
#
# Puts a temporary PhotoFrame folder with a mode active today on the card,
# starts the debug build and runs scripts/perf/frame-times.sh. The folder is
# removed afterwards; a card that already has one is refused.
#
# Usage: scripts/device/check-effect-perf.sh <snow|confetti> [minutes]
# Set ANDROID_SERIAL when more than one device is attached.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"
# shellcheck source=../lib/stage.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/stage.sh"

effect="${1:-}"
[[ "$effect" == snow || "$effect" == confetti ]] || pf_die "usage: $0 <snow|confetti> [minutes]"
minutes="${2:-10}"

pf_stage_card "$effect" 3
pf_start_frame
sleep 5
"$ADB" logcat -d -s PhotoFrame | grep -q '"stage-check"' || pf_die "the mode is not active"
"$REPO_ROOT/scripts/perf/frame-times.sh" "$minutes" "$PF_PACKAGE_DEBUG"
