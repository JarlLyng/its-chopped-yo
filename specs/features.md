# Features

What the app does today, screen by screen, on both platforms. Read this before writing about a
feature or changing one. What the app does **not** do is listed in `AGENTS.md` ("Features that do NOT
exist"); that list wins over anything that seems implied here. The audio processing itself is
`specs/audio-processing.md`.

## The free flow

The app (`ios/App`, `android/app`) has the free flow of the first version (hub
`ItsChoppedYo/screen-flow.md`):

- import one WAV or AIFF file (system picker, or from another app);
- see it before and after;
- pick one of the built-in format presets in `presets/presets.json` (named by format, never by
  machine);
- play the result;
- save it to a folder or share it.

Pro tools are shown with a badge and open a Pro sheet. Settings has dither, privacy, licenses and the
self-test.

## Pro screens

1. **Edit** (`EditView.swift`, `EditScreen` in `Screens.kt`) trims by dragging two handles that snap
   to a zero crossing, fades in and out in milliseconds (one curve for both) and normalizes to the
   spec's targets.
2. **Slice** (`SliceView.swift`, `SliceScreen`) cuts the result into 2 to 64 equal slices (spec
   section 9). A tap on the display plays one. Save writes a folder "<name> slices" with the numbered
   files (iOS: one folder document; Android: a folder created in the one the user picks), and Share
   hands out all of them.
3. **Chain** (`ChainView.swift`, `ChainScreen`) joins several files in equal slots (spec section 10)
   with the preset only: add files, move them up or down, more slots than files. A tap on a slot plays
   its file, and Save writes one file "<first name>_chain".
4. **Batch** (`BatchView.swift` with `BatchModel`, `Batch.kt` with `BatchScreen`) converts files or a
   whole folder with one preset into a new folder "<folder> chopped" inside one the user picks,
   keeping the subfolders. Files are read and written one at a time, and what cannot be read is listed
   with the reason.
5. **Your own preset** (`CustomPresetView.swift`, `CustomPresetScreen`) makes a preset from a list of
   sample rates, 16 or 24 bit, mono (L+R), left only, right only or stereo, and WAV or AIFF. It is
   named and given an id by its format (`Presets.custom`), so the same format is one preset. The
   user's presets are kept on the phone in the same JSON as presets.json.
6. **Record** (`RecordView.swift` with `Recorder`, `Record.kt` with `RecordScreen`) records from the
   input the system uses into a 24-bit WAV, at most `Edit.maxRecordingSeconds`, and opens it on the
   file screen like any other file. The microphone rules are in `specs/privacy.md`.

The rules that turn a gesture or a key into frames, and the slice file names, are `Edit` in both
cores, with the same tests; the spec case runners use the same file names.

## Pro, the purchase

Pro is one one-time product on both stores, `com.iamjarl.itschoppedyo.pro`. The store records are in
`specs/stores.md`.

- **iOS** (`Store.swift`, StoreKit 2): the Pro sheet shows the App Store's price, buys and restores.
  `proUnlocked` is true only when the Apple account owns it, in every build, TestFlight's included
  (testers buy in the sandbox, free). The one exception is a Debug build started with `-screenshots`
  for App Store captures (`Screenshots.swift`, compiled into Debug builds only). A run from Xcode buys
  from `ios/App/Pro.storekit`, a local test store, and `ItsChoppedYoTests` runs the purchase against
  it (`xcodebuild test`, see `project.yml`).
- **Android** (`Store.kt`, Google Play Billing 9.2.1, with `ProOwnership` and its tests in
  `app/src/test`): every release build asks Google Play, Play internal testing's included, so a tester
  buys as a license tester. A purchase is acknowledged, a pending one opens nothing yet, and Google
  Play is asked again each time the app comes to the front. Debug builds open Pro without a purchase,
  since an emulator usually has no Google account. There is no test unlock in release builds, so a
  release bundle can go from internal testing to production as it is.

## The look

Both apps share one look, "the panel": a display that is always dark (the dark theme's tokens in both
modes) over a panel of keys with LEDs and small printed group labels, one big pad per screen
(`ios/App/ItsChoppedYo/Panel.swift`, `android/app/.../Screens.kt`). The display text comes from
`Describe` in the cores, so it reads the same on both. Every iOS screen goes through `PanelScreen`
(see `specs/building.md`, "Resizable on iOS"). Both apps are built for large text and the screen
reader (VoiceOver on iOS, TalkBack on Android).

The app icon (iOS `Assets.xcassets/AppIcon`, light, dark and tinted; Android
`res/mipmap-anydpi/ic_launcher.xml`, adaptive with a monochrome layer) is a placeholder until the
owner has a real one.
