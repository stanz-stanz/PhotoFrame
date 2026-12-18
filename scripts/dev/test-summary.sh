#!/usr/bin/env bash
# Prints one line per test suite from the last device test run, and fails if
# any suite has failures or errors, or if no results exist.
#
# Usage: scripts/dev/test-summary.sh

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

results="$REPO_ROOT/app/build/outputs/androidTest-results/connected/debug"
shopt -s nullglob
files=("$results"/TEST-*.xml)
[[ ${#files[@]} -gt 0 ]] || pf_die "no device test results in $results"

total=0
bad=0
while IFS= read -r line; do
    name="$(sed -n 's/^<testsuite name="\([^"]*\)".*/\1/p' <<<"$line")"
    tests="$(sed -n 's/.* tests="\([0-9]*\)".*/\1/p' <<<"$line")"
    failures="$(sed -n 's/.* failures="\([0-9]*\)".*/\1/p' <<<"$line")"
    errors="$(sed -n 's/.* errors="\([0-9]*\)".*/\1/p' <<<"$line")"
    printf '%-60s tests=%-4s failures=%-3s errors=%s\n' "$name" "$tests" "$failures" "$errors"
    total=$((total + tests))
    bad=$((bad + failures + errors))
done < <(grep -ho '<testsuite name="[^"]*"[^>]*>' "${files[@]}")

echo "device tests: $total run, $bad failed"
[[ "$bad" -eq 0 && "$total" -gt 0 ]]
