#!/bin/bash
# Builds a signed bundle for Google Play, as WODrounds does.
#
#   android/scripts/bundle-release.sh
#
# The upload key is ~/.android/keystores/itschoppedyo-upload.jks (alias "upload"), and its password
# is in the macOS keychain under the service "itschoppedyo-android-upload". The password is never
# printed or written to a file. The Sentry DSN comes from SENTRY_DSN in the environment or from
# sentry.dsn in android/local.properties (git-ignored), and the script stops without a whole one.
#
# Release builds go through R8, so a stack trace needs this bundle's mapping to be read. Play gets it
# inside the bundle. For Sentry, the script gives the build a new ProGuard UUID and keeps the mapping
# under it in ~/.android/mappings/itschoppedyo/ (outside the repo), ready to upload to Sentry with
# sentry-cli upload-proguard --uuid <uuid>.
#
# Pro is bought through Google Play in every release build (Store.kt), so the same bundle goes to
# internal testing first and can be promoted to production later. Raise versionCode in
# app/build.gradle.kts before each upload: Play takes every number once.
set -euo pipefail

if [ $# -ne 0 ]; then
    echo "Usage: $0" >&2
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

uuid="$(uuidgen | tr '[:upper:]' '[:lower:]')"
version_code="$(grep -E '^[[:space:]]*versionCode = [0-9]+' "$here/app/build.gradle.kts" | grep -oE '[0-9]+')"

cd "$here"
CHOPPED_UPLOAD_STORE="$store" CHOPPED_UPLOAD_PASSWORD="$password" \
    ./gradlew --console=plain -q :app:bundleRelease -PsentryDsn="$dsn" -PsentryProguardUuid="$uuid"

mapping="$here/app/build/outputs/mapping/release/mapping.txt"
[ -f "$mapping" ] || { echo "No R8 mapping at $mapping." >&2; exit 1; }
kept="$HOME/.android/mappings/itschoppedyo"
mkdir -p "$kept"
cp "$mapping" "$kept/$version_code-$uuid-mapping.txt"
echo "Mapping: $kept/$version_code-$uuid-mapping.txt (ProGuard UUID $uuid)" >&2
echo "$here/app/build/outputs/bundle/release/app-release.aab"
