# FocusBlock

A simple Android app that blocks chosen social media apps during scheduled times:

- **Hides them from your app menu** — FocusBlock acts as your home launcher: a minimalist home screen (wallpaper, clock, date) with a swipe-up app drawer that only lists allowed apps, so blocked apps cannot be found by scrolling or searching.
- **Blocks them at runtime** — an AccessibilityService watches the foreground app; if a blocked app is opened during an active schedule, a full-screen block screen appears instead.
- **Schedules** — set a start/end time (overnight windows like 22:00–07:00 work) and pick the days of the week.
- **Per-app lock modes** — pick each app as **Timed** (blocked only during the schedule window, usable again once it ends) or **Always** (blocked around the clock). Both modes can be mixed freely; a draw-a-pattern passcode (stored only as a salted PBKDF2 hash) is required to open a blocked app early or enter Settings while Always apps are blocked.
- **Very permanent mode** — the strictest lock: after pattern setup and a confirmation dialog, every currently blocked app is forced to Always and can no longer be removed or changed from inside the app. New apps can still be added afterwards as Timed or Always. The only way to remove the mode itself is to **uninstall FocusBlock**.
- **Hide FocusBlock** — optional toggle (on by default) that keeps FocusBlock itself out of the launcher grid.

## Setup

1. Open the `FocusBlock` folder in **Android Studio** (it will generate the Gradle wrapper on first sync; if not, run `gradle wrapper` once).
2. Build and install on a device (minSdk 24 / Android 7.0+).
3. When prompted in the app (or via long-press home screen → Home app → **Always**), **set FocusBlock as your default Home app**. This is what makes the home button land in FocusBlock and keeps blocked apps out of your stock app drawer; the accessibility service handles OS-level blocking either way.
4. Open FocusBlock → Settings:
   - enable blocking,
   - set the time window and days,
   - tap **Choose apps to block** and tick each social media app as **Timed** (schedule only) or **Always** (around the clock),
   - tap **Open accessibility settings** and enable the **FocusBlock** service.

## How it works

| Component | Role |
|---|---|
| `MainActivity` | Minimalist home screen: wallpaper, clock/date, focus status; swipe up or tap **All apps** for the drawer, long-press for wallpaper & settings |
| `AppDrawerActivity` | App menu with search; filters blocked apps out of the grid while blocking is active |
| `SettingsActivity` | Schedule (times, days) + enable toggle |
| `AppPickerActivity` | Multi-select list of installed apps; each app is marked Timed or Always |
| `BlockMonitorService` | AccessibilityService; intercepts foreground launches of blocked apps |
| `BlockActivity` | Full-screen "App blocked" screen, auto-dismisses when the schedule ends |
| `ScheduleStore` | SharedPreferences-backed schedule, per-app lock modes, pattern hash, and lock-mode state |
| `PatternLockView` | Custom 3x3 draw-a-pattern view used for setup and unlock |
| `PatternSetupActivity` / `UnlockActivity` | Pattern entry screens (setup asks twice; unlock verifies against the hash) |

## Notes

- Blocking at runtime relies on the Android **Accessibility Service** (the standard mechanism available to regular apps). Hiding apps relies on FocusBlock being the **default home launcher**.
- "Very permanent" means no in-app off switch. Android itself always allows the device owner to uninstall the app or revoke its permissions in system settings — no regular app can prevent that.
- On Android 13+, apps must be granted the `QUERY_ALL_PACKAGES` visibility to list other apps; it is declared in the manifest.
