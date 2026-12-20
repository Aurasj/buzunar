# Buzunar

**An Android expense tracker built for AI agents like Dot.**

Tell your agent what you spent, earned, lent, or repaid — it updates your ledger automatically through Google Sheets, so you don’t have to open the app or fill out forms yourself.

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Google Sheets](https://img.shields.io/badge/Sync-Google%20Sheets-0F9D58?logo=googlesheets&logoColor=white)
![Version](https://img.shields.io/badge/version-0.5.0-25272B)
![License](https://img.shields.io/badge/license-MIT-blue)

**[Download latest APK (v0.5.0)](https://github.com/Aurasj/buzunar/releases/latest)** · **[Agent Guide (`AGENTS.md`)](AGENTS.md)** · English & Romanian · RON & EUR

---

## Built for AI agents (like Dot)

Most expense trackers expect you to tap through forms every time you buy something. **Buzunar flips that workflow:** you keep talking to your AI agent (such as Dot), and it logs transactions for you directly into a private Google Sheet that Buzunar owns.

```mermaid
flowchart LR
    You["You<br/>(voice or text)"] -->|"I spent €5 on the bus"| Agent["AI Agent (e.g. Dot)"]
    Agent -->|"Appends literal row"| Inbox["Google Sheet · Inbox"]
    Inbox -->|"Auto-import on open<br/>or pull-to-refresh"| App["Buzunar Android App<br/>(Room ledger on phone)"]
    App -->|"Updates snapshot<br/>& estimates"| Sheet["Summary · Ledger · Processed"]
    Sheet -.->|"Reads latest synced state"| Agent
```

### How to set it up

1. Connect **Google Sheets** in **Settings** — Buzunar creates a private `Buzunar` spreadsheet in your Google Drive (using only the `drive.file` scope).
2. Grant Dot (or another trusted AI agent) read/write access to that spreadsheet and share the rules in [`AGENTS.md`](AGENTS.md).
3. Talk or type naturally — the agent appends a row to **Inbox**. Buzunar validates and imports it automatically the next time you open the app, or right away when you pull down on **Home**.

### Example prompts for your agent

| You say | What the agent does |
| --- | --- |
| *"I spent €5 on the bus"* | Converts to RON using your rate and appends an `Expense` row to `Inbox` (`Category: Transport`). |
| *"Log my salary of €1,500"* | Converts to RON using your rate and appends an `Income` row to `Inbox`. |
| *"I lent Alex €20, due Friday"* | Appends a `Lent` row in RON with `Category: Loan` and `Due` date. |
| *"Alex paid me back €20"* | Looks up the original loan ID in `Ledger` and appends a `Received` row in RON. |
| *"Can I afford a €30 purchase today?"* | Reads `Summary` (with last sync time) and compares against today's allowance, payday funds, and weekly target — without logging it. |

*The ledger and Google Sheet store amounts in **RON**, so when you mention EUR the agent converts using the rate you confirm (and asks if it's missing or ambiguous).*

### Spreadsheet layout

| Sheet | Who writes | Purpose |
| --- | --- | --- |
| **Summary** | Buzunar | Last sync time, balance, loan totals, weekly budget, payday estimates, pending duplicates, rejected rows, and month-to-date comparisons. |
| **Ledger** | Buzunar | Full transaction history including `ID`, `LoanID`, `Due`, and signed `ChangeRON`. |
| **Inbox** | AI agent | Append-only queue for new rows (`ID`, `Date`, `Type`, `RON`, `Category`, `Title`, `Note`, `LoanID`, `Due`). |
| **Processed** | Buzunar | IDs already handled (imported or skipped) so entries are never imported twice. |

> [!NOTE]
> Possible duplicates wait for your confirmation on the phone, and invalid rows are reported by row number in **Summary**. Edits and deletions happen in the app. Buzunar also works **100% offline** with manual entry and requires no bank connection.

---

## App features

- **Home** — Monthly balance card, income/expense and loan summaries, collapsible weekly budget bar (red shows spending over target), payday allowance, one-tap favorites with undo, today's transactions, and pull-to-refresh sync with an unsynced-changes indicator.
- **History** — Day-grouped collapsible list, calendar filter view, and accent-insensitive search across titles, categories, notes, and types.
- **Stats** — Monthly expense overview, income vs. net savings/deficit, interactive month-to-month comparison, category breakdown, and expandable monthly report (opening/closing balance, net loan flow, daily average, largest expense, savings rate).
- **Loans** — Track money `Lent` and `Borrowed` with optional due dates, link `Received`/`Paid` repayments to the original loan, and prevent overpayments or backdated repayments.
- **Recurring transactions** — Daily, weekly, monthly, or yearly schedules for income and expenses, with pause/resume, stop (keeping history), and duplicate checks.
- **Budget & payday planning** — Advisory Monday–Sunday weekly target plus payday (days 1–31; short months use the last day). Reserves scheduled expenses and loan repayments due before payday, and calculates remaining allowance for today separately from the recalculated daily average.
- **Custom categories** — Built-in categories plus custom income/expense presets with icons and colors.
- **Privacy-friendly alerts** — Optional notifications for posted/upcoming recurring payments, due loans, monthly reports, new Dot imports, backup failures, and a Sunday ~8 pm weekly summary (counts and percentage changes, no amounts).
- **Bilingual & multi-currency** — English and Romanian UI. Ledger totals are stored in integer RON cents; optional EUR entry and display use a manual exchange rate.

---

## Home screen widgets

Buzunar ships with two polished, dark-themed Android widgets that stay in sync with your ledger automatically (in English or Romanian, RON or EUR):

| Widget | What you get |
| --- | --- |
| **Buzunar 2×2** | Today's spending, color-coded trend vs. your completed-day monthly average (`↓` green / `↑` coral), transaction counts for today and this month, and a quick `+` button to log a transaction straight from the home screen. |
| **Buzunar 4×2** | Everything in the 2×2 widget plus a crisp **7-day spending bar chart** with today highlighted. |

To add one: long-press your home screen → **Widgets** → **Buzunar** → choose **2×2** or **4×2**. Tapping the widget opens the app; tapping `+` jumps straight to the add form.

> [!NOTE]
> Widgets display today's spending without requiring biometric unlock.

---

## Privacy, security & recovery

- **Google Sheets data** — Syncing uploads balances, transactions, loans, notes, and budget estimates to the `Buzunar` spreadsheet in your Google Drive. Anyone granted access to that sheet can read it. Pausing sync keeps the file in Drive; a fresh setup creates a new spreadsheet.
- **Biometrics & App Lock** — The eye button uses strong biometrics to reveal hidden totals. App Lock is separate, supports biometrics or device screen lock, re-locks in the background, and sets `FLAG_SECURE` to block screenshots and recents previews. Note that individual entries, report details, and home screen widgets can remain visible.
- **Encrypted backups** — Manual and automatic daily `.buzunar` backups are encrypted with **AES-256-GCM** using **PBKDF2-HMAC-SHA256** (600,000 iterations, minimum 10-character password). Keep your password separately — it cannot be recovered. Import limit is 16 MiB.
- **Safe restores** — Daily backups store an Android Keystore-wrapped password and keep a local atomic recovery copy (`noBackupFilesDir`, deleted if you uninstall or clear app data). Restoring always shows a preview first, replaces local records, and pauses sync and daily backups. Android auto-backup is disabled (`allowBackup="false"`).

---

## Installation

1. Download **`Buzunar-0.5.0.apk`** (and optional `.sha256` checksum) from the **[latest release](https://github.com/Aurasj/buzunar/releases/latest)**.
2. Open the APK on an Android 8.0+ phone. To update, install over the existing app without uninstalling (must be signed with the same key).
3. Pick your language and currency, enter your opening balance, and optionally connect Google Sheets in **Settings**.

---

## Building from source (Windows)

Requirements: **Git**, **JDK 17** (or 21), **Android SDK Platform 35**, **Build Tools 34.0.0**, and **Platform Tools** with `JAVA_HOME` and `ANDROID_HOME` set. The Gradle 8.9 wrapper is included.

```powershell
git clone https://github.com/Aurasj/buzunar.git
Set-Location buzunar
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
```

That command and the manual **Buzunar Android** GitHub Actions workflow produce unsigned APKs.

- **Local signing & USB deploy:** On a configured signing machine, `.\deploy.ps1 -BuildOnly` outputs a signed APK to `app/build/usb/outputs/apk/release/Buzunar.apk`, and `.\deploy.ps1` installs it over USB. Signing keys live outside the repo in `%LOCALAPPDATA%\Buzunar\Signing`.
- **Google Sheets OAuth:** To enable sync in your own build, enable the Google Sheets API in Google Cloud and register an Android OAuth client for package `ro.buzunar` with your signing certificate's SHA-1. Add test users if the consent screen is in testing mode. The app requests only the `drive.file` scope.

See [`AGENTS.md`](AGENTS.md) for code conventions, Room migrations, backup compatibility, and release steps.

---

## License

Licensed under the [MIT License](LICENSE).
