# FocusBlock

A simple, free Android app that blocks chosen apps during your focus hours — open source (GPL-3.0), no account, no ads, no network permission.

- **Hides them from your app menu** — FocusBlock can act as your home launcher: a minimalist home screen (wallpaper, clock, date) with a swipe-up app drawer that only lists allowed apps, so blocked apps cannot be found by scrolling or searching.
- **Home on a schedule (optional)** — set a "normal launcher" and FocusBlock hands the Home press back to it outside your focus windows, so out of hours you get your usual launcher and in hours you get the barebones focus home.
- **Blocks them at runtime** — an AccessibilityService watches the foreground app; if a blocked app is opened during an active window, a full-screen block screen is drawn instantly as an accessibility overlay (the blocked app never gets a visible frame).
- **Multiple schedules** — set any number of daily time windows (overnight windows like 22:00–07:00 work) and pick the days of the week for each.
- **Per-app lock modes** — mark each app **Timed** (blocked only during your windows, usable again once they end) or **Always** (blocked around the clock). Both modes can be mixed freely; a draw-a-pattern passcode (stored only as a salted PBKDF2 hash) is required to open a blocked app early or enter Settings while Always apps are blocked.
- **Very permanent mode** — the strictest lock: after pattern setup and a confirmation dialog, every currently blocked app is forced to Always and can no longer be removed or changed from inside the app. New apps can still be added afterwards as Timed or Always. Note that Android system settings (clear app data, force stop, revoking the accessibility permission) always remain available — the mode is a speed bump, not a cage.
- **Hide FocusBlock** — optional toggle (on by default) that keeps FocusBlock itself out of the launcher grid.

## Build

1. Clone this repository. The Gradle wrapper is committed, so no extra setup:
   ```
   cd FocusBlock
   ./gradlew assembleDebug        # debug APK in app/build/outputs/apk/debug/
   ./gradlew testDebugUnitTest    # JVM unit tests for the blocking policy
   ```
2. Open the `FocusBlock` folder in Android Studio, or build from the CLI as above. Requires JDK 17+ and Android SDK with platform 37 (compileSdk 37, targetSdk 36, minSdk 24).
3. For a signed release build, create `keystore.properties` in the Gradle project root (`FocusBlock/`; never commit it — it and `*.jks` are gitignored):
   ```
   storeFile=/absolute/path/to/release.jks
   storePassword=...
   keyAlias=...
   keyPassword=...
   ```
   then run `./gradlew assembleRelease`. Without it, release builds fall back to the debug key.

## Setup on device

1. Install the APK (minSdk 24 / Android 7.0+). Sideloaded apps need "install from unknown sources" once.
2. Open FocusBlock — a guided setup checklist walks you through: pick apps to block, pick the times (a default window is pre-filled), turn on the blocker service, and optionally make FocusBlock your Home app so blocked apps are hidden from the drawer. The blocker step deep-links straight to FocusBlock's accessibility page; on Android 13+, enable "Allow restricted settings" from that page's three-dot menu first.
3. During focus windows, pressing Home shows the minimalist FocusBlock home; outside them it hands off to your normal launcher (see Settings → "Use FocusBlock only during focus hours").

## How it works

| Component | Role |
|---|---|
| `MainActivity` | Minimalist home screen: wallpaper, clock/date, focus status; swipe up or tap **All apps** for the drawer, long-press for wallpaper & settings; crash-safe fallback UI |
| `AppDrawerActivity` | App menu with search; filters blocked apps out of the grid while blocking is active; long-press an app for app info or uninstall |
| `SettingsActivity` | Window list (add/edit/delete), enable toggle, lock modes |
| `AppPickerActivity` | Multi-select list of installed apps; each app is marked Timed or Always |
| `BlockMonitorService` | AccessibilityService; detects foreground changes via a `ForegroundSource` and shows the block surface |
| `BlockOverlay` | Block screen drawn as a `TYPE_ACCESSIBILITY_OVERLAY` window (no flicker, no background activity start) |
| `BlockActivity` | Fallback block screen for devices that refuse the overlay window |
| `BlockPolicy` | Pure, unit-tested decision logic for windows/days/overnight/DST and lock modes |
| `ScheduleStore` | SharedPreferences-backed persistence (windows, per-app lock modes, pattern hash, lock-mode state) |
| `WindowCodec` | Pure-Kotlin persistence codec for the window list |
| `TempUnlockRegistry` | Process-wide record of pattern-granted temporary unlocks |
| `PatternLockView` | Custom 3x3 draw-a-pattern view used for setup and unlock |
| `PatternSetupActivity` / `UnlockActivity` | Pattern entry screens (setup asks twice; unlock verifies against the hash) |

## Privacy

No `INTERNET` permission, no analytics, no third-party SDKs, `allowBackup=false`. The accessibility service is used only to detect the foreground package name; see [docs/privacy-policy.md](docs/privacy-policy.md). A diagnostic log (Settings → Diagnostic log) is written only to the app's private storage and is never transmitted.

## Distribution notes

- Free everywhere: Google Play, GitHub Releases, F-Droid. No billing, no ads; optional donations via the project page.
- Store listing, privacy policy, and Play Console declaration notes live in [docs/](docs/).
- Play requires targetSdk ≥ 36 (set) and will review the Accessibility API and `QUERY_ALL_PACKAGES` declarations; the code isolates foreground detection behind `ForegroundSource` so a UsageStats-based implementation can replace the accessibility one if the declaration is rejected.
- The project is licensed under GPL-3.0 (see [LICENSE](LICENSE)); change it before publishing if you prefer a different license.

## Known limitations

- Blocking relies on the Android **Accessibility Service** (the standard mechanism available to regular apps) and hiding apps relies on FocusBlock being the **default home launcher**. Both are revocable in system settings at any time.
- While the phone is locked or the screen is off, no block surface is shown — it would cover the lock screen and hide the system's fingerprint prompt (e.g. an NFC payment approval). Blocking resumes as soon as the phone is unlocked.
- The scheduled home handoff keeps FocusBlock as the system Home app and delegates to your normal launcher outside focus windows; Android does not allow the home role itself to be time-boxed, so each Home press out of hours is one extra hop (a quick handoff, no UI flash).
- Web versions of blocked apps (e.g. a social network in a browser) are not blocked — block the browser too if that matters to you.
- "Very permanent" has no in-app off switch, but Android system settings (clear data, force stop, revoke accessibility) always remain available.
- On Android 13+, sideloaded apps need "Allow restricted settings" enabled in system settings before their accessibility service can be turned on.
