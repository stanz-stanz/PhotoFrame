#!/usr/bin/env bash
# Builds the app (task 3.3).
#
# Usage: scripts/dev/build.sh [debug|release]   (default: debug)
# The release build needs the signing properties from design D12.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

variant="${1:-debug}"
case "$variant" in
    debug) task="assembleDebug" ;;
    release) task="assembleRelease" ;;
    *) pf_die "unknown variant '$variant' (use debug or release)" ;;
esac

cd "$REPO_ROOT"
./gradlew "$task" --console=plain

apk="$REPO_ROOT/app/build/outputs/apk/$variant/app-$variant.apk"
[[ -f "$apk" ]] || pf_die "expected APK not found: $apk"
echo "APK: $apk"
