# Buzunar

Buzunar is an Android expense tracker built for AI agents like Dot. Tell Dot **“I spent 5 lei on the bus”** and it can record the expense for you. You don’t have to open the app or fill out a form.

**[Download the latest APK](https://github.com/Aurasj/buzunar/releases/latest)** · Android 8.0+ · English and Romanian · RON and EUR

## How it works with Dot

1. Connect Google Sheets in **Settings**. Buzunar creates a private spreadsheet in your Google Drive.
2. Give Dot or another trusted agent permission to read and edit that spreadsheet.
3. Speak or type naturally. The agent adds a row to the spreadsheet’s **Inbox**. Buzunar checks and imports it automatically the next time you open the app. Pull down on Home to sync immediately.

Try asking **“Log my salary of 4,500 lei”** or **“How much can I spend today before payday?”** The agent answers from the last sync. Possible duplicates wait for your confirmation. Edit or delete existing transactions in the app.

Buzunar also works offline with manual entry. No bank connection is required. [Agent integration guide](AGENTS.md)

## Getting started

Download the APK under **Assets** and open it on your phone. To update, install over the existing app without uninstalling. Choose your language and currency, then enter your opening balance. Amounts are stored in RON cents. EUR uses a manual exchange rate. Existing entries are edited in RON.

- **Home** shows today’s transactions, one-tap favorites and a weekly budget bar. Tap the bar for details. Red shows spending above your target.
- **History** groups entries by day and supports calendar filters and searches with or without accents.
- **Stats** compares months and breaks down spending by category.
- **Settings** manages loans, recurring entries, categories, alerts, backups and app lock. Record repayments against the original loan.

Set your weekly target and payday under **Budget & payday**. Weeks run Monday through Sunday. The estimate reserves recurring expenses and outstanding loan payments due before payday. Today’s remaining allowance accounts for spending already made. Record salary separately when it arrives.

## Privacy and recovery

Sync sends balances, transactions, notes and budget estimates to Google Sheets. Anyone with spreadsheet access can read them. Pausing sync leaves the file in Drive. A fresh setup creates a new spreadsheet.

The eye button requires biometrics to reveal hidden totals. App lock is separate. Individual entries, report details and widget spending can remain visible. Optional weekly notifications show counts and percentage changes without amounts.

Export an encrypted `.buzunar` backup and verify it using the restore preview. Keep the password separately. The import limit is 16 MiB. Daily backups require persistent read and write access. The local recovery copy is lost if you uninstall or clear app data. Restoring replaces local records and pauses sync and daily backups.

## Windows development

Use Git, JDK 21, Android SDK Platform 35, Build Tools 34.0.0 and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`. The Gradle 8.9 wrapper is included.

```powershell
git clone https://github.com/Aurasj/buzunar.git
Set-Location buzunar
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
```

This command and the manual GitHub Actions workflow produce unsigned APKs. On the configured signing PC, `.\deploy.ps1 -BuildOnly` creates a signed APK at `app/build/usb/outputs/apk/release/Buzunar.apk`. Run `.\deploy.ps1` to install it over USB. Signing credentials live outside the repository in `%LOCALAPPDATA%\Buzunar\Signing`.

For Sheets integration, enable the Google Sheets API and register an Android OAuth client for `ro.buzunar` with the signing certificate’s SHA-1. Add test users if required. The app requests the `drive.file` scope.
