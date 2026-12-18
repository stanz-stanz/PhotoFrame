#!/usr/bin/env bash
# Creates the release keystore (task 3.2, design D12), outside the repository,
# at ~/.config/photo-frame/release.jks. keytool asks for one password, typed
# twice, so it never appears on a command line; the keystore format uses it
# for both the store and the key. Refuses to overwrite an existing key:
# a provisioned tablet only accepts updates signed with the same key.
#
# Usage: scripts/dev/make-keystore.sh
# Afterwards, add to ~/.gradle/gradle.properties:
#   photoframe.storePassword=<the password>
#   photoframe.keyPassword=<the same password>
# and back up release.jks and the password somewhere safe.

# shellcheck source=../lib/env.sh
source "$(dirname "${BASH_SOURCE[0]}")/../lib/env.sh"

keystore="$HOME/.config/photo-frame/release.jks"
[[ ! -e "$keystore" ]] || pf_die "$keystore already exists; never replace the release key"
mkdir -p "$(dirname "$keystore")"
chmod 700 "$(dirname "$keystore")"
"$JAVA_HOME/bin/keytool" -genkeypair -keystore "$keystore" -alias photoframe \
    -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Photo frame"
[[ -f "$keystore" ]] || pf_die "keytool did not create $keystore (run this in a normal Terminal, not through the ! prompt)"
chmod 600 "$keystore"
echo "Created $keystore. Now add the password to ~/.gradle/gradle.properties (both properties) and back both up."
