#!/usr/bin/env bash
# Prints the OpenSpec task progress of the v1 change.
#
# Usage: scripts/dev/progress.sh [change-name]   (default: add-photo-frame-v1)

set -euo pipefail

change="${1:-add-photo-frame-v1}"
openspec_bin="$(command -v openspec || echo "$HOME/.local/npm-global/bin/openspec")"
[[ -x "$openspec_bin" ]] || { echo "error: openspec CLI not found" >&2; exit 1; }
command -v jq >/dev/null || { echo "error: jq not found" >&2; exit 1; }

cd "$(dirname "${BASH_SOURCE[0]}")/../.."
"$openspec_bin" instructions apply --change "$change" --json |
    jq -r '"\(.progress.complete)/\(.progress.total) tasks complete (\(.state))"'
