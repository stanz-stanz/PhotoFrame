#!/usr/bin/env bash
# Proves that the build gates still catch what they are meant to catch, by
# adding a deliberate violation for each, expecting the gate to fail, and then
# removing it. Run after changing build or lint configuration.
#
#   1. :core rejects an API newer than JDK 8 (design D2).
#   2. ktlint rejects a style violation (task 3.1).
#   3. asciiSourceCheck rejects a non-ASCII character (decision D-007).
#
# Usage: scripts/dev/probe-gates.sh

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

cd "$REPO_ROOT"
probe_dir="core/src/main/kotlin/local/photoframe/core"
probe="$probe_dir/GateProbe.kt"
log="$REPO_ROOT/build/probe-gates.log"
mkdir -p "$(dirname "$log")"
trap 'rm -f "$probe"' EXIT

expect_failure() {
    local name="$1" task="$2" content="$3"
    printf '%b' "$content" >"$probe"
    if ./gradlew "$task" --console=plain -q >"$log" 2>&1; then
        rm -f "$probe"
        pf_die "gate '$name' did NOT fail on its probe"
    fi
    rm -f "$probe"
    echo "PASS: $name rejects its probe"
}

expect_failure "JDK 8 API limit" ":core:compileKotlin" \
    'package local.photoframe.core\n\ninternal val probe: List<String> = java.util.List.of("x")\n'
expect_failure "ktlint" "ktlintCheck" \
    'package local.photoframe.core\n\ninternal val   probe=1\n'
expect_failure "ASCII sources" "asciiSourceCheck" \
    'package local.photoframe.core\n\ninternal val probe = "caf\xc3\xa9"\n'

./gradlew :core:compileKotlin ktlintCheck asciiSourceCheck --console=plain -q >"$log" 2>&1 ||
    pf_die "the gates fail on the clean tree; see $log"
echo "PASS: clean tree passes all three gates"
