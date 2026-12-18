# App Store screenshots

The hub's recipe (`DESIGN.md`, "Recipe for an app repo"), in this repo:

1. **Capture.** Build the app for the simulator in Debug, then per device:

   ```bash
   appstore/capture.sh <simulator UDID> <path to ItsChoppedYo.app> appstore/raw/<version>/<device> [screen ...]
   ```

   It makes the sounds with `make_samples.py` (made from scratch, so no one else's recording is in a
   screenshot), puts them in the app's Documents/Screenshots, sets the status bar to 9:41 and starts
   the app once per screen with `-screenshots -screen <name>`. `ios/App/ItsChoppedYo/Screenshots.swift`
   (Debug builds only) opens the screen and feeds the sounds through the real reader and the real
   core. Screens: `start`, `file`, `edit`, `slices`, `chain`, `batch`, `presets`, `customPreset`.
   Use the iPhone 6.9" and iPad 13" simulators for their slots.

2. **Compose** with the hub alongside this repo:

   ```bash
   <hub>/.venv/bin/python <hub>/tools/appstore_screenshots.py batch appstore/manifest.json
   ```

   The look is the hub's 2026-11-26 default: a light ground, the app's purple key colour as the
   glow, a heavy centred headline with one lime chip (the display's colour, black text), a short
   subline and at most three stickers of real facts. Every Pro screen has a "Pro" sticker. On iPad
   the app's column is small in the 13" screen, so each iPad poster lifts the display out as an
   enlarged card (`callout`, the display's box in the raw capture). The capture script sets the
   simulator to US English and light mode first, for an English store page.

3. **Check** each poster next to its raw capture (no sticker over what the shot is about), and the
   captions against the hub's `VOICE.md`. Captions are public copy.

`appstore/<version>/` holds one set per release; delete a superseded set, git keeps it.

## Google Play

The Play set uses the same captions and stickers: `appstore/manifest-play.json`, slot
`android-phone` (1080x1920), into `appstore/1.0/android-phone/`. The raw captures in
`raw/1.0/android/` come from the Play release build on a Galaxy, with the sounds from
`make_samples.py` in a folder on the phone and Pro bought. Samsung ignores Android's demo mode, so
the status bar (the top 100 px there, above the app) is painted black, the app's own background;
nothing of the app is changed. The phone's folder is deleted afterwards. Compose with:

```bash
<hub>/.venv/bin/python <hub>/tools/appstore_screenshots.py batch appstore/manifest-play.json
```

`play/make_graphics.py` makes Play's icon and feature graphic.
