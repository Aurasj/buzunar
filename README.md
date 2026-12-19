# Buzunar

Android 8+ personal ledger built with Kotlin, Room and Jetpack Compose. Choose Romanian or English and RON or EUR at first launch or in Settings. New entries accept the selected currency. A manual EUR rate converts input to RON at save time. Existing entries are edited in RON to preserve exact amounts. Changing the rate only changes the display. The local database works without a Google account.

## Windows development

Use JDK 21, the included Gradle 8.9 wrapper, Android SDK Platform 35, Build Tools 34.0.0, and Platform Tools. Set JAVA_HOME and ANDROID_HOME. Run from the repository root in PowerShell.

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
```

This produces an unsigned release. The GitHub Actions workflow runs manually and produces the same unsigned format.

On the configured signing PC, the following commands use the existing Buzunar PKCS12 and Windows user-protected password under %LOCALAPPDATA%\Buzunar\Signing. Never commit signing files. Keep a separate secure backup accessible independently of this Windows profile.

```powershell
.\deploy.ps1 -BuildOnly
.\deploy.ps1
.\deploy.ps1 -Offline
```

The script verifies the signature, updates one authorized USB device with adb install -r and launches the app. It never uninstalls an existing app. Use -Serial to choose one specific device. Offline builds require all dependencies to be cached. Signed output is app/build/usb/outputs/apk/release/Buzunar.apk. Increment versionCode before distributing a new release.

## Google Sheets and Dot

Enable Sheets API and register an Android OAuth client for ro.buzunar and the signing certificate SHA-1. Add your Google account to the testing audience. In Settings choose Connect Google Sheets. The app creates a spreadsheet called Buzunar with the drive.file scope. No server, API key or client secret is needed in this repository.

The phone is the source of truth. When connected, sync runs at app launch, when pulling down on Home or tapping Sync now. Inbox is append-only. The app validates entries and stores imported IDs in Room so repeat refreshes do not recreate deleted entries. Summary, Ledger and Processed are generated on the next sync. Never edit these three tabs manually. See [Dot instructions](DOT.md).

This sync is for one phone. Reinstalling the app does not restore a previous spreadsheet. Pausing sync does not delete cloud data or revoke Google permissions. Review Google account access separately. Start with fictional entries and verify the round trip before relying on it.

## Backup and scheduling

A password-protected .buzunar file includes ledger rows, loan links, imported Dot IDs, category presets, schedules, language, the manual EUR rate, weekly budget, payday and favorites. Use Settings to export it to a document provider or restore it on a fresh install after choosing language. The password cannot be recovered. The current reader accepts files up to 16 MiB. Verify an export with the preview before relying on it. Restoring replaces local records and pauses Sheets sync and daily copies. Biometrics, Google authorization and notification permission are device-specific.

Optional daily copies update a single separate file. The provider must allow a persistent write grant. Keep independent dated exports too. A device-bound Android Keystore key protects the locally stored daily-copy password. A lost phone or a reinstall still requires the original password to open the portable file.

Schedules use the original date as their anchor. Pausing skips missed dates, stopping keeps historical entries. WorkManager checks locally every six hours subject to Android scheduling, with catch-up on open. Alerts are opt-in. Both widgets display today's spending, daily and monthly transaction counts and a quick-add button without authentication. The wide widget also plots the last seven days of expenses, including today, even across month boundaries. The arrow compares today's expenses to the average of all earlier calendar days this month, including zero-spend days. No percentage is shown until there is a positive baseline. Sheets imports only run on app launch or manual sync. Long-press Home and choose Widgets to add the compact or wide Buzunar widget.

Home hides balances and totals. Stats masks income, expenses and net savings by default. Category amounts, opening and closing balances and other details remain visible in Stats. Each reveal requires strong biometric authentication, independently of the optional app lock. Individual transactions remain visible on Home (today) and in History (selected month). History groups transactions into collapsible days. Search ignores case and diacritics.

Record repayments against the original loan. Lending increases the amount owed to you. Borrowing increases the amount you owe. Rent goes under expenses and can be scheduled as a recurring payment.

Pending device checks for 0.4.0: upgrade from 0.2.0 without data loss, lock and file picker return, manual and daily backup recovery, repeated sync, month end and leap dates, permission denial, widget privacy and quick entry.


## Planning

Settings → Budget & payday accepts a weekly target in the display currency and a payday from 1 to 31. Clear either field to disable it. Weeks run Monday through Sunday and count expenses only. The red part of the bar is spending above the target. Payday starts a new cycle, capped to the last day in shorter months. Record the salary separately. The app subtracts unpaid loans due before payday (including overdue loans) and scheduled expenses up to but excluding payday. The daily average recalculates after each entry. Today's remaining allocation adds back today's unreserved spending before dividing by days left, then subtracts that spending. Scheduled charges and payments on loans already reserved do not reduce the daily allowance twice. Unknown expenses and loans without a due date are excluded.

Star an expense or income and save it. Tap its Home shortcut once to post a new transaction for today. Undo is available briefly after deletion or quick entry. Remove shortcuts from Settings. Stats → Compare months compares the selected month to an earlier month, using a matching cutoff for the current month.

## Review and recovery

- Transactions with different IDs on the same day and with the same type and amount prompt for review when their category or title matches. Loans compare names and repayments compare loan IDs. Same-ID Dot retries are ignored. Pending imports and scheduled items do not change totals until accepted. Skipping a Dot item records its ID as processed. Decisions are published at the next sync.
- Home and Settings show an unsynced indicator when the current snapshot differs from the last successful upload. It checks local changes only. Pull to refresh to read new Inbox items.
- Weekly alerts use local Sunday around 20:00, with a catch-up window through Monday morning if Android delays background work. They show counts and percentage change without amounts. Enable notifications in Settings to use this option.
- Daily backups now need persistent read and write access. If an older document is write-only, re-enable daily backup with a new file. A verified encrypted recovery copy stays in app-private storage on the phone and can be previewed with the backup password. It does not survive uninstall or clearing app data. Keep a separate external backup.
- Room migration 3 to 4 creates the pending review queue. Existing backups without pending rows remain readable.
