# focusblock-app

**FocusBlock** — a simple, free, open-source Android app blocker. Block
distracting apps during your focus hours. No account, no ads, no subscription,
no network permission.

👉 **[Open the app project →](FocusBlock/)** (README with features, build
instructions, and setup guide)

- Free and open source under GPL-3.0
- Blocks chosen apps during configurable daily time windows (incl. overnight),
  or around the clock per app, with a pattern unlock
- Works as an optional home launcher so blocked apps are hidden from the drawer
- Nothing ever leaves your device: no `INTERNET` permission, no analytics,
  `allowBackup=false`

## Download

Grab the latest signed APK from
[Releases](https://github.com/itsaShane/focusblock-app/releases), or build from
source: `cd FocusBlock && ./gradlew assembleDebug`.

## Note for sideloading on Android 13+

After installing, open **Settings → Accessibility → FocusBlock** and enable
"Use FocusBlock". If the toggle is greyed out, tap the app entry and turn on
**"Allow restricted settings"** first — Android requires this for sideloaded
apps' accessibility services.
