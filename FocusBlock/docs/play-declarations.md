# Play Console declarations — preparation notes

Fill these in Play Console under App content / Policy when submitting.

## Data safety
- Data collection: **No**. The app has no INTERNET permission and collects,
  transmits, or shares no data.
- Data types: none collected.
- Security: passcode stored only as a salted PBKDF2 hash; `allowBackup=false`;
  all other data is device-local only.

## Accessibility API (App content > Policy > Accessibility)
- Declares use of the Accessibility API: **Yes**.
- Use case: "Detect when a blocked app is opened from any launcher or
  notification so a block screen can be shown." This is the app's core
  function.
- In-app prominent disclosure implemented: tapping "Open accessibility
  settings" first shows a dialog explaining exactly what the service can see
  (foreground package name only) and that no data leaves the device.
- Note: reviewers may ask for a narrower API. The codebase isolates foreground
  detection behind `ForegroundSource`; a `UsageStatsManager`-based source can
  be swapped in if the accessibility declaration is rejected.

## QUERY_ALL_PACKAGES
- Declared with justification: the app's core function is to let the user pick
  any installed app to block, which requires package visibility.

## Sensitive permissions summary for review video
Show: app picker listing apps, enabling the accessibility service from system
settings, a blocked app being intercepted by the block screen.

## Target API level
- targetSdk 36 (Play requires >= 36 for new apps and updates since
  2026-08-31).

## Monetization
- Decision: **free, no billing**. The app contains no Play Billing code and no
  `INTERNET` permission, which keeps the "nothing leaves your device" claim
  true end to end.
- Optional: link to an external donation page (GitHub Sponsors / Ko-fi) from
  the listing. Allowed by Play policy since there is no digital content to
  unlock.
