#!/bin/bash
# Builds a signed bundle for Google Play, as WODrounds does.
#
#   android/scripts/bundle-release.sh test    # for Play internal testing: Pro opens, "0.1-test"
#
# The upload key is ~/.android/keystores/itschoppedyo-upload.jks (alias "upload"), and its password
# is in the macOS keychain under the service "itschoppedyo-android-upload". The password is never
# printed or written to a file. The Sentry DSN comes from SENTRY_DSN in the environment or from
# sentry.dsn in android/local.properties (git-ignored), and the script stops without a whole one.
#
# Only "test" exists until purchases are built: a store bundle must be built without the Pro test
# unlock, from a build that has purchases, and never by promoting a test bundle (AGENTS.md).
set -euo pipefail

mode="${1:-}"
if [ "$mode" != "test" ]; then
    echo "Usage: $0 test" >&2
    echo "Only bundles for internal testing exist until purchases are built." >&2
    exit 2
fi

here="$(cd "$(dirname "$0")/.." && pwd)"
store="$HOME/.android/keystores/itschoppedyo-upload.jks"
service="itschoppedyo-android-upload"

[ -f "$store" ] || { echo "No upload key at $store." >&2; exit 1; }

dsn="${SENTRY_DSN:-}"
if [ -z "$dsn" ] && [ -f "$here/local.properties" ]; then
    dsn="$(grep -E '^sentry\.dsn=' "$here/local.properties" | head -1 | cut -d= -f2- || true)"
fi
case "$dsn" in
    https://*@*) ;;
    *) echo "No whole Sentry DSN (SENTRY_DSN, or sentry.dsn in android/local.properties)." >&2; exit 1 ;;
esac

password="$(security find-generic-password -s "$service" -w 2>/dev/null)" || {
    echo "No password in the keychain under \"$service\"." >&2; exit 1; }

cd "$here"
CHOPPED_UPLOAD_STORE="$store" CHOPPED_UPLOAD_PASSWORD="$password" \
    ./gradlew --console=plain -q :app:bundleRelease -PproTestUnlock=true -PsentryDsn="$dsn"
echo "$here/app/build/outputs/bundle/release/app-release.aab"
