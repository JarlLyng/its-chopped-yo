#!/bin/sh
# Xcode Cloud runs this before every xcodebuild action. Modeled on Walkful's.
#
# Without a DSN the app quietly skips Sentry (Telemetry.swift), so an archive without one would
# reach testers with crash reports off and say so nowhere. Stop the archive instead. Builds and
# tests (no archive) still run without it.

set -e

[ "${CI_XCODEBUILD_ACTION}" = "archive" ] || exit 0

if [ -n "${CI_PRIMARY_REPOSITORY_PATH}" ]; then
  APP="${CI_PRIMARY_REPOSITORY_PATH}/ios/App"
else
  APP="$(cd "$(dirname "$0")/.." && pwd)"
fi
LOCAL_XCCONFIG="$APP/Config/Sentry.local.xcconfig"

if [ -z "${SENTRY_DSN}" ]; then
  echo "error: SENTRY_DSN is not set on this Xcode Cloud workflow, so this archive would have no crash reports. Add it under Environment as a secret, then build again."
  exit 1
fi

# The same rule as Telemetry.dsn: https:// and an @, or it counts as none.
case "${SENTRY_DSN}" in
  https://*@*) ;;
  *) echo "error: SENTRY_DSN does not look like a DSN (https://<key>@<host>/<project>), so this archive would have no crash reports."; exit 1 ;;
esac

# And the value the build reads: an xcconfig takes "//" as a comment, so the slashes must be
# written as $(SLASH).
if ! grep -q '^SENTRY_DSN = https:$(SLASH)$(SLASH).*@' "$LOCAL_XCCONFIG" 2>/dev/null; then
  echo "error: ios/App/Config/Sentry.local.xcconfig is missing or wrong, so the app would read an empty or cut-off DSN."
  exit 1
fi
