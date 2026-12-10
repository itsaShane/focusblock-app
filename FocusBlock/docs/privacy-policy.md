# Privacy policy — FocusBlock

Last updated: 2026-12-10

FocusBlock ("the app") does not collect, transmit, or share any personal data.

- The app requests no network permission and contains no analytics, ads, or
  third-party SDKs. Nothing ever leaves your device.
- Blocked-app list, schedule windows, lock modes, theme, and the pattern
  passcode hash are stored only in local app storage on your device
  (`SharedPreferences`). The passcode is stored only as a salted PBKDF2 hash.
- The app's accessibility service is used solely to detect which app is in the
  foreground so it can display the block screen over blocked apps. It does not
  read, log, or transmit any other screen content.
- `allowBackup` is disabled, so settings are not backed up to cloud services.

## Permissions
- Accessibility service: required to detect and block foreground apps.
  Revocable at any time in system settings.
- `QUERY_ALL_PACKAGES`: required to list installed apps in the picker.
- Home app role (optional): required to hide blocked apps from the app drawer.

## Contact
Open an issue on the project repository.

## Children
The app is not directed at children under 13 and collects no data from anyone.
