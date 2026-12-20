# Store records

How the app and Pro are set up in the App Store and on Google Play. What is live right now is in the
stores and on GitHub, not here.

## Both stores

- The app is `com.iamjarl.itschoppedyo` on both: the bundle ID and the package name, which are
  permanent.
- The app is free. Pro is one non-consumable, one-time product, `com.iamjarl.itschoppedyo.pro`. Its
  base price is in the hub.
- The privacy policy is `https://itschoppedyo.iamjarl.com/privacy.html` (`docs/privacy.html`).

## App Store

- iPhone and iPad. Not offered on Apple silicon Macs or Apple Vision Pro, where it is untested.
- Every country but China mainland: it would need a security assessment and an AIGC declaration
  there.
- Manual release: an approved version goes live only when the owner releases it.
- Test builds come from Xcode Cloud (`specs/building.md`).
- Pro: Family Sharing on (the owner, 2026-12-12; it cannot be turned off again), every country but China mainland as the
  app, an English name and description, and a review screenshot (kept in `store-assets/`, not
  committed). Apple takes the first non-consumable only together with a new app version.

## Google Play

- Play App Signing holds the app signing key. Uploads go through the Play API with the hub's keyless
  `play-publisher` service account (`specs/building.md`).
- Production: every country and region Play lists, with managed publishing off, so an approved
  release goes live at once.
- App access for the reviewer: Pro opens with a one-time promo code. The codes are kept outside the
  repo, and a redeemed code is gone, so put a new one in before the next review.
- Pro: one-time, purchase option `buy`, the hub's base price converted by Google to every region Play
  offers, and new regions on.
- License testers: the "IAMJARL testers" list, which Play applies to every app on the account. The owner's account is on it.
