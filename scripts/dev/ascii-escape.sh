#!/usr/bin/env bash
# Rewrites every non-ASCII character in the given Kotlin files as a \uXXXX
# escape (docs/development.md: Kotlin sources are printable ASCII). Characters outside
# the Basic Multilingual Plane are not expected in this project and are refused.
set -euo pipefail
[[ $# -gt 0 ]] || { echo "usage: $0 <file.kt>..." >&2; exit 2; }
for file in "$@"; do
  perl -CSD -pi -e 'die "character above U+FFFF in $ARGV\n" if /[^\x{0}-\x{FFFF}]/; s/([^\x00-\x7F])/sprintf("\\u%04x", ord($1))/ge' "$file"
done
