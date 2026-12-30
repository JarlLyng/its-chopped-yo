# Privacy: the microphone, crash reports and Google's purchase log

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
  providers are removed). The SDK adds Android's `INTERNET` permission. A report uses it, and so does
  Google's purchase log (below).
- The user is `anonymous`. `beforeSend` removes `contexts.device.id` (and on iOS
  `app.device_app_hash`, and the container UUID in frame and image paths).
- A report keeps the device model and its language, region and time zone. The SDKs add them by
  themselves: `contexts.culture` and `device.locale` on iOS, `device.locale` and `device.timezone` on
  Android. They point to no person and no device, and the privacy policy names them.
- On Android a report also has, read from a crash in the 1.0 (5) code (sentry-android 8.64.0, API 36,
  2026-12-30): maker, Android build and kernel, processor, memory, screen, storage, battery level and
  temperature, charging, orientation, network type and signal strength, VPN, `boot_time`,
  `app_start_time`, `rooted`, `isSideLoaded`, each of the app's permissions with whether it is granted,
  the open activity's name, and breadcrumbs for the app's lifecycle, the network and the battery. The
  user was `anonymous` and `device.id` was gone. The privacy policy names these.
- On iOS (sentry-cocoa 9.32.0, 2026-12-30) a report also has more than the model. Read from a crash of a
  Release build on an iOS 27 simulator: `app_start_time`, `build_type`, processor type, memory,
  `low_power_mode`, `rooted`, the kernel version, and breadcrumbs for the app's lifecycle and its
  screens. The user was `anonymous`, and `device.id` and `device_app_hash` were gone. Read in the SDK's
  source, since a simulator or a plain crash does not show them: battery level, charging, thermal state,
  orientation, the hinge of a folding iPhone, processor count, network type, calendar and clock format,
  and breadcrumbs for taps, battery, rotation, keyboard, screenshots taken, clock changes and the
  network. The privacy policy names these. Not read from a real iPhone.
- Both SDKs also report when the app stops responding (`enableAppHangTracking`, `anrEnabled`, both on by
  default). The app leaves them on, and the privacy policy says so.
- Sample file names and paths are the user's content: replace them with `<path>` in messages,
  exceptions and breadcrumbs.
- The organization's scrubbing replaces the random parts of Android's `/data/app/` paths with
  `[Filtered]`.
- Android release builds are obfuscated, so Sentry shows their stack traces with R8's names until that
  build's mapping is uploaded under its UUID (`sentry-cli upload-proguard --uuid`). That needs a Sentry
  auth token, which this repo does not have yet (the owner's decision).

## Google's purchase log (Android)

The Play Billing Library (9.2.1) logs to Google by itself, through `com.google.android.datatransport`.
Nothing in this repo asks it to. Measured on 2026-12-30 with the 1.0 (5) code, built with R8 and
without a DSN, on an emulator (API 36) without Play's billing service:

- `MainActivity.onResume` calls `store.refreshNow()`, which connects to Google Play. The library then
  writes events (`PLAY_BILLING_LIBRARY`) to the app's database
  `com.google.android.datatransport.events`, at every start, with no purchase.
- A scheduled job (`JobInfoSchedulerService`) posts them to `firebaselogging.googleapis.com`. The
  server answered 200, and the sent events left the database.
- An event holds the package name, `versionCode`, the library's version, the error text, brand, maker,
  model, device, hardware, build ID and fingerprint, the Android version, language, country, time zone
  offset, network type and the operator's code (MCC and MNC).
- It also holds a random 64-bit number, made with the billing client. It was new at each of three
  starts and the same while one start lasted, so it ties together one start, not a phone.
- No account, advertising ID, installation ID or file name was seen in it.
- **Not measured:** a phone with a working billing service, a purchase or a restore.

Measure again when the billing library is upgraded. The database can be read on an emulator with
`adb root`, and `setprop log.tag.TRuntime.CctTransportBackend VERBOSE` shows the upload in `logcat`.

## Disclosure

`PrivacyInfo.xcprivacy` (`ios/App/ItsChoppedYo/`, with the app's own UserDefaults reason, CA92.1), the
privacy policy and Play Data safety name crash data, performance data and other diagnostic data
("Crash logs, Diagnostics").
