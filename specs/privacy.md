# Privacy: the microphone and crash reports

The rules are in `AGENTS.md` ("Conventions"). This file has the detail. The app follows the hub's five
rules and recipe for telemetry (`PROJECT_STANDARDS.md`, "Privacy-first"). Change the privacy policy
(`docs/privacy.html`) before the app handles data differently.

## Microphone

Decided by the owner (2026-11-29):

- It is asked for only when Record is tapped, with the text "Records sound from the microphone so you
  can turn it into a sample. The recording stays on this device." (`NSMicrophoneUsageDescription` on
  iOS; "this device" for iPad, the owner, 2026-12-13. Android's text says "this phone", with
  `RECORD_AUDIO`.)
- Recordings never leave the device, so the store privacy labels do not change. The privacy policy
  says the microphone is used only on the phone. Check that against Apple's and Google's definitions
  before a store submission.
- No choice of input and no word about USB interfaces until the owner has tested one (`AGENTS.md`,
  "Features that do NOT exist").

## Crash reports (Sentry)

Decided by the owner: anonymous crash reports only, with Sentry, on both platforms, from the first
version users get. No feature counts.

- The code: `ios/App/ItsChoppedYo/Telemetry.swift` (sentry-cocoa, `exactVersion` in `project.yml`) and
  `android/app/.../Telemetry.kt` (`sentry-android-core`, pinned in `app/build.gradle.kts`), with
  `Scrub` in both cores and the same tests.
- Off until a build has a DSN. Without one the SDK is never started and writes nothing (checked on the
  simulator and on an Android phone: no Sentry files in the app's data). Recheck the anonymity at every
  SDK upgrade.
- One Sentry project for both platforms, `itschoppedyo` (Error Monitoring only).

### Where the DSN goes, never in this repo

- iOS reads the `SENTRY_DSN` build setting into the Info.plist key `SentryDSN`. The setting comes from
  `ios/App/Config/Sentry.xcconfig`, empty, which includes the git-ignored
  `Config/Sentry.local.xcconfig` (one line, `SENTRY_DSN = https:$(SLASH)$(SLASH)...`, since an
  xcconfig reads `//` as a comment). Xcode Cloud writes that file from the workflow's secret.
- Android reads the Gradle property `sentryDsn` into `BuildConfig.SENTRY_DSN` (`-PsentryDsn=...` or
  `~/.gradle/gradle.properties`). `android/scripts/bundle-release.sh` passes it.
- A DSN that does not start with `https://` or has no `@` counts as none.
- So crash reports come only from iOS builds made by Xcode Cloud and Android bundles made by
  `bundle-release.sh`. Other local builds and every CI build have no DSN. Build locally without one, so a
  local build sends nothing; an Android build for testers gets its DSN from the owner.
- Before a tester or store upload, check the built app has a whole DSN:
  `/usr/libexec/PlistBuddy -c "Print :SentryDSN" <app>/Info.plist` on iOS, and `BuildConfig.java` under
  `android/app/build/generated` on Android.

### What is sent and what is not

- Crash reports only: no sessions, no tracing, no MetricKit, no session replay, no screenshots, no
  view hierarchy.
- Android starts Sentry only from `ChoppedApp` (`io.sentry.auto-init` is false and the SDK's start-up
  providers are removed). The SDK adds Android's `INTERNET` permission, used only to send a report.
- The user is `anonymous`. `beforeSend` removes `contexts.device.id` (and on iOS
  `app.device_app_hash`, and the container UUID in frame and image paths).
- A report keeps the device model and its language, region and time zone. The SDKs add them by
  themselves: `contexts.culture` and `device.locale` on iOS, `device.locale` and `device.timezone` on
  Android. They point to no person and no device, and the privacy policy names them.
- Sample file names and paths are the user's content: replace them with `<path>` in messages,
  exceptions and breadcrumbs.
- The organization's scrubbing replaces the random parts of Android's `/data/app/` paths with
  `[Filtered]`.
- Android release builds are obfuscated, so Sentry shows their stack traces with R8's names until that
  build's mapping is uploaded under its UUID (`sentry-cli upload-proguard --uuid`). That needs a Sentry
  auth token, which this repo does not have yet (the owner's decision).

### Disclosure

`PrivacyInfo.xcprivacy` (`ios/App/ItsChoppedYo/`, with the app's own UserDefaults reason, CA92.1), the
privacy policy and Play Data safety name crash data, performance data and other diagnostic data
("Crash logs, Diagnostics").
