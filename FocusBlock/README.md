# FocusBlock

A simple Android app that blocks chosen social media apps during scheduled times:

- **Hides them from your app menu** — FocusBlock acts as your home launcher and only lists allowed apps, so blocked apps cannot be found by scrolling or searching.
- **Blocks them at runtime** — an AccessibilityService watches the foreground app; if a blocked app is opened during an active schedule, a full-screen block screen appears instead.
- **Schedules** — set a start/end time (overnight windows like 22:00–07:00 work) and pick the days of the week.
- **Permanent mode** — blocked apps stay blocked around the clock; a draw-a-pattern passcode (stored only as a salted SHA-256 hash) is required to open a blocked app or enter Settings.
- **Very permanent mode** — the strictest lock: after pattern setup and a confirmation dialog, blocking cannot be disabled from anywhere inside the app. The only way to remove it is to **uninstall FocusBlock**.
- **Hide FocusBlock** — optional toggle (on by default) that keeps FocusBlock itself out of the launcher grid.

## Setup

1. Open the `FocusBlock` folder in **Android Studio** (it will generate the Gradle wrapper on first sync; if not, run `gradle wrapper` once).
2. Build and install on a device (minSdk 24 / Android 7.0+).
3. When prompted in the app (or via long-press home screen → Home app → **Always**), **set FocusBlock as your default Home app**. This is what makes the home button land in FocusBlock and keeps blocked apps out of your stock app drawer; the accessibility service handles OS-level blocking either way.
4. Open FocusBlock → Settings:
   - enable blocking,
   - set the time window and days,
   - tap **Choose apps to block** and tick the social media apps,
   - tap **Open accessibility settings** and enable the **FocusBlock** service.

## How it works

| Component | Role |
|---|---|
| `MainActivity` | Home launcher; filters blocked apps out of the grid and search while the schedule is active |
| `SettingsActivity` | Schedule (times, days) + enable toggle |
| `AppPickerActivity` | Multi-select list of installed apps to block |
| `BlockMonitorService` | AccessibilityService; intercepts foreground launches of blocked apps |
| `BlockActivity` | Full-screen "App blocked" screen, auto-dismisses when the schedule ends |
| `ScheduleStore` | SharedPreferences-backed schedule, pattern hash, and lock-mode state |
| `PatternLockView` | Custom 3x3 draw-a-pattern view used for setup and unlock |
| `PatternSetupActivity` / `UnlockActivity` | Pattern entry screens (setup asks twice; unlock verifies against the hash) |

## Notes

- Blocking at runtime relies on the Android **Accessibility Service** (the standard mechanism available to regular apps). Hiding apps relies on FocusBlock being the **default home launcher**.
- "Very permanent" means no in-app off switch. Android itself always allows the device owner to uninstall the app or revoke its permissions in system settings — no regular app can prevent that.
- On Android 13+, apps must be granted the `QUERY_ALL_PACKAGES` visibility to list other apps; it is declared in the manifest.
