# Building, testing and shipping

The commands a session runs most are in `AGENTS.md` ("Build & run"). This file has the rest.

## Test files and the cores

- `python3 tools/make_testdata.py` regenerates `testdata/` from the reference implementation
  (`tools/reference.py`). A change to the spec changes the reference and the testdata in the same
  commit; both cores must then pass unchanged expectations.
- `swift test` (repo root) runs the Swift core against every case.
- `cd android && ./gradlew :core:testDebugUnitTest` runs the Kotlin core against every case. Set
  `JAVA_HOME` to a JDK 17 and `sdk.dir` in `android/local.properties`.
- `:core:assembleDebug` builds the NDK library. `:core:connectedDebugAndroidTest` runs every case on a
  connected device or emulator (ART and the NDK library), with the test files packed into the test
  APK's assets.
- Both apps' self-test and both test suites run the same case runner: `ios/ChoppedSpecRunner` and
  `android/core/src/sharedTest`.
- libsamplerate is always compiled with the flags in `third_party/libsamplerate/README.md`, in all
  four builds it lists (`-ffp-contract=off`, never `-ffast-math`).

## Design tokens

`iamjarl-design` is pinned to v1.38.0 on both platforms: iOS through the `IAMJARLDesignTokens` package
(`exactVersion` in `ios/App/project.yml`), Android through an unedited copy of
`dist/kotlin/DesignTokens.kt` from the tag in `android/app/src/main/kotlin/com/iamjarl/design/`. Upgrade both
together.

## iOS

- `cd ios/App && xcodegen generate` (XcodeGen 2.46.0; the `.xcodeproj` is generated, not committed),
  then build in Xcode. The team (`DEVELOPMENT_TEAM`, IAMJARL's) and automatic signing are set in
  `project.yml`, since Xcode Cloud needs them.
- Test builds go through Xcode Cloud (the hub's `ItsChoppedYo/test-builds.md`). The workflow starts on
  the `release` branch, archives the shared scheme `ItsChoppedYo` and sends it to TestFlight internal
  testing. `ios/App/ci_scripts/ci_post_clone.sh` generates the project, puts
  `ci_scripts/Package.resolved` in it (Xcode Cloud does not resolve packages itself; make it again
  after a package change, as the script says) and writes the DSN from the workflow's `SENTRY_DSN`
  secret. `ci_pre_xcodebuild.sh` stops an archive without a whole DSN. The workflow and its secret are
  the owner's, in Xcode.
- App Store screenshots (`appstore/README.md`): `appstore/capture.sh` puts sounds made by
  `appstore/make_samples.py` in a simulator's app and starts a Debug build once per screen with
  `-screenshots -screen <name>`; the hub's `tools/appstore_screenshots.py batch appstore/manifest.json`
  turns the raw captures into posters in `appstore/<version>/`.

### Resizable on iOS

The app is resizable and ready for iPhone Duo from the start. Every orientation is allowed
(`ios/App/project.yml`; all four on iPad), and there is no `UIRequiresFullScreen`. Every screen goes
through `PanelScreen` (`Panel.swift`): the background fills the window, and the column and the bottom
bar stop at `DesignTokens.Container.sm` and sit in the middle. Size comes from the layout
(GeometryReader) only. Try every new screen on the iPhone Duo simulator closed, half open, open and
rotated (Xcode's Device Hub shows each), and check that the state survives the switch. Apple's guide:
https://developer.apple.com/iphone-duo/prepare/

## Android

- **One emulator per app** (the hub's `PROJECT_STANDARDS.md` §1): this repo's AVD is
  `ItsChoppedYo_Pixel` on port 5600 (`emulator -avd ItsChoppedYo_Pixel -port 5600`). Send every adb
  command with `-s emulator-5600`, and check `adb -s emulator-5600 emu avd name` first.
- `cd android && ./gradlew :app:installDebug` installs a debug build. The self-test is in debug builds
  only. Release builds lock Pro until Google Play says the account owns it.
- Saving uses the system's save dialog with the MIME type Android's own table gives for the extension
  (`audio/x-wav`), or the system puts " (1)" after ".wav" when the name is taken.
- `play/make_graphics.py` makes Play's 512 px icon and 1024x500 feature graphic in `play/1.0/` from the
  iOS icon and the design system's JetBrains Mono.

### Signed bundles for Play

- `android/scripts/bundle-release.sh` builds a signed bundle. Raise `versionCode` in
  `app/build.gradle.kts` before each upload.
- The upload key is `~/.android/keystores/itschoppedyo-upload.jks` (alias `upload`, PKCS12). Its
  password is in the macOS keychain under `itschoppedyo-android-upload`, never printed or written to a
  file. Without the key, release builds are unsigned, as in CI. Play App Signing holds the app signing
  key.
- The DSN comes from `SENTRY_DSN` or `sentry.dsn` in the git-ignored `android/local.properties`; the
  script stops without a whole one.
- Release builds go through R8 (shrunk, optimized and obfuscated; Play asks for it). The JNI bridge
  keeps its names through `core/consumer-rules.pro`; nothing else is found by reflection.
- The script gives each bundle a new ProGuard UUID (`-PsentryProguardUuid`, read into
  `BuildConfig.SENTRY_PROGUARD_UUID` and Sentry's `proguardUuid`) and keeps its mapping as
  `~/.android/mappings/itschoppedyo/<versionCode>-<uuid>-mapping.txt`, outside the repo. Play gets the
  mapping inside the bundle.
- Uploads go through the Play API with the hub's keyless `play-publisher` service account, which has
  access to this app.
