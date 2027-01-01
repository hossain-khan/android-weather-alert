# Developer Portal

## Overview

The Developer Portal is an internal debug-only suite of testing and debugging tools for Weather Alert. It lets developers and QA engineers exercise alert flows, notifications, background workers, database state, and preferences without waiting for real weather conditions or manually editing app data.

**Key properties**

- **Internal debug only:** available when `BuildConfig.DEBUG && BuildConfig.FLAVOR == "internal"`. `prodDebug` no longer shows a dead portal button.
- **Single data layer:** all tools go through `DevToolsRepository`; screens do not touch DAOs directly.
- **Safe cleanup:** test alerts are prefixed with `[TEST]`, destructive actions require confirmation, and the portal only exists in internal debug builds where all app data is test data.
- **Accurate diagnostics:** exact SQL counts, real `app.db` path/size (including WAL sidecars), notification permission/channel status, and WorkManager state via Flows.

## Accessing the Portal

1. Build/install the **internal debug** variant (`internalDebug`).
2. Open **About App** from the app.
3. Tap **🔧 Developer Portal**.

The portal is not included in production builds. The `prod` flavor provides no-op navigation stubs and the entry button is hidden outside the internal debug flavor.

## Available Tools

The hub shows build info (version, commit hash, variant), current test-data counts, grouped tool sections, and a **Clean Test Data** action.

### Hub — Build & Test Data

- Shows app version, git commit, build variant, **Test Alerts**, **History**, and **Forecast Cache** counts.
- **Refresh Stats** reloads the counts.
- **Clean Test Data** (with confirmation) deletes:
  - alerts whose notes start with `[TEST]`
  - all history entries (this is an internal debug build, so history is test data)
  - all cached forecasts

### 1. Alert Simulator

**Purpose:** Create test alerts for different cities and thresholds.

- **Quick Presets** create alerts immediately:
  - Toronto Snow - Low (1mm)
  - NYC Rain - High (25mm)
  - Buffalo Snow - Medium (10mm)
  - Chicago Rain - Custom (15mm)
- **Custom Alert Builder:**
  - Popular-city chips plus city autocomplete (search by prefix, ordered by population).
  - Category dropdown (Snow / Rain).
  - Threshold field with decimal keyboard and inline validation (`> 0`).
  - Notes field; the repository always ensures a `[TEST]` prefix so alerts cannot escape cleanup.
- **Test Alerts list:** shows created test alerts; individual delete and **Delete All** (confirmed).

### 2. History Simulator

**Purpose:** Generate test alert-history data for history views, statistics, and filtering.

- **Quick Templates:**
  - Recent Alerts: 5 entries in last 24 hours
  - This Week History: 15 entries over 7 days
  - Last Month Mixed: 30 entries over 30 days
  - Stress Test: 100 entries over 90 days
- **Custom Generator:**
  - Count slider 1–100.
  - Start/end date pickers (validated so start must be before end).
  - Generates entries between the selected dates.
- **Generated data properties:**
  - `alertId = null` (no foreign-key requirement on an alert, so generation works on fresh installs).
  - Random mix of snow/rain alerts across realistic sample cities.
  - Inserted in a single batch transaction.
- **Statistics card:** total history, last 7 days, last 30 days, snow/rain counts.
- **Management Actions:** **Clear History** (confirmed) deletes all history entries. The portal only runs in internal debug builds, where history is test data; no separate test-data flag is needed.

### 3. Notification Tester

**Purpose:** Verify notification permission/channel state, notification appearance, deep links, snooze actions, and receiver behavior.

- **Notification Diagnostics card:**
  - `POST_NOTIFICATIONS` permission status (Android 13+).
  - App notifications enabled status.
  - Alert channel presence + importance.
  - **Request permission** (when not granted), **Notification settings**, **Refresh status**.
- **Quick Presets** populate the form: Snow Alert (Toronto), Rain Alert (Seattle), High Snow (Buffalo), No Notes.
- **Custom Configuration:** category, city, current value slider (0–100mm), threshold slider (0–50mm), reminder notes.
- **Actions & Snooze Testing:**
  - Choose an existing alert via chips or type an alert ID; validation reports whether the ID exists.
  - **Send Test Notification:** requires granted permission + enabled notifications + an existing alert. Posts with that alert ID so the notification's tap target and Snooze 1 day/1 week actions work end-to-end.
  - **Test Snooze:** broadcasts to `SnoozeAlertReceiver`, polls the database briefly, and reports the actual `snoozedUntil` timestamp when applied.
  - **Send Debug Preset:** posts the hard-coded debug notification (permission-gated).
- If permission is missing, actions are disabled and the diagnostics card explains why.

### 4. WorkManager Tester

**Purpose:** Trigger, reschedule, cancel, and inspect the weather-check workers.

- Observes `WeatherAlertWork` (periodic) and `WeatherAlertWork_DEBUG` (one-time) via `WorkManager.getWorkInfosForUniqueWorkFlow` — no blocking main-thread polling.
- **Worker Status:** schedule interval, last execution time, periodic/debug states, next scheduled run (from WorkManager when available, otherwise an estimate). Explains constraints (network connected, battery not low) and why work may remain `ENQUEUED`.
- **Actions:**
  - **Run Weather Check Now:** schedules the one-time debug worker.
  - **Reschedule Periodic Worker:** re-enqueues the periodic worker using the current preferred interval.
  - **Cancel All Workers** (confirmed): cancels both unique works.
- **Worker Details:** ID, state, run attempt count, tags, stop reason (for `FAILED`/`CANCELLED`), and next schedule time.
- Detailed logs: `adb logcat -s Worker-TAG DevPortal`.

### 5. Database Inspector

**Purpose:** Inspect and export the Room database (`app.db`).

- **Statistics** (SQL `COUNT(*)` queries, no full-table loads):
  - Cities, Alerts, History Entries, Cached Forecasts
  - Database Size and Last Modified include WAL/SHM sidecar files
  - **Refresh Statistics** button
- **Database Information:** actual resolved path (`.../databases/app.db`), existence status, **Copy Database Path** with snackbar feedback.
- **Quick Data Views** open scrollable dialogs:
  - View Alerts (up to 20)
  - View Recent History (up to 20)
  - Sample Cities (top 20 by population)
- **Export Database to Downloads:**
  - Runs `PRAGMA wal_checkpoint(TRUNCATE)` to produce a consistent snapshot.
  - Writes via `MediaStore.Downloads` (scoped-storage compatible, no legacy storage permissions).
  - Location: `Downloads/WeatherAlertDevTools/weather_alert_db_<timestamp>.db`.
  - Progress indicator while exporting; failure reasons reported via snackbar.

### 6. State Management

**Purpose:** View/edit preferences and API keys, reset state, and manage the forecast cache.

- **Current Preferences:** weather service, update frequency, onboarding complete, last check time, and masked API key values (last 4 characters only).
- **Edit Preferences:**
  - Weather service dropdown (all enabled services; debug builds include Open-Meteo).
  - Update interval chips: 6 / 12 / 18 hours. Saving triggers the app's existing preference observer to reschedule WorkManager.
- **API Keys:** rows for OpenWeatherMap, Tomorrow.io, WeatherAPI, and Visual Crossing:
  - Shows masked key / "Not set".
  - **Set/Replace** opens a password-masked dialog; blank keys are rejected.
  - **Clear** (confirmed) removes a single provider key.
  - **Clear All API Keys** (confirmed) removes all four.
- **Cache Management:** exact cached forecast count, Refresh, and **Clear Cache** (confirmed) which deletes all rows in `city_forecasts`.
- **Reset Actions (all confirmed):**
  - Reset Onboarding (takes effect on next app launch)
  - Reset Update Frequency (12 hours default)
  - Clear All Preferences (resets onboarding, interval, API keys, weather service to WeatherAPI, and last check time to 0)

## Best Practices

- Use **Clean Test Data** on the hub or per-tool cleanup actions before sharing builds/screenshots.
- Alerts created by the developer tools always carry `[TEST]`; history generated by tools does not link to a real alert. The internal debug build contains only test data, so clearing history deletes all entries.
- Prefer creating a test alert first before testing notification actions/snooze, so alert IDs resolve.
- WorkManager may keep a worker `ENQUEUED` if device constraints (network/battery) are unmet; check the constraint note in the WorkManager Tester.

## Troubleshooting

| Problem | Resolution |
|---|---|
| Developer Portal button not visible | Ensure you're on an `internalDebug` build (flavor `internal`, build type `debug`). `prodDebug` is intentionally unsupported. |
| Notification not appearing | Open Notification Tester → check diagnostics. Grant permission if needed, confirm app notifications/channel are enabled, then **Refresh status** and retry. |
| Snackbar says alert not found | Create a test alert in Alert Simulator (or pick an existing alert chip) and use that ID. |
| Snooze doesn't apply | Requires an existing alert ID; Test Snooze reports the resulting `snoozed_until` or failure. Check `adb logcat -s DevPortal SnoozeAlertReceiver`. |
| Worker stays ENQUEUED | Constraints require network connected and battery not low. |
| Export fails | Check available storage and MediaStore availability; error reason is shown in the snackbar. |
| Onboarding reset doesn't show immediately | Cold start the app again; onboarding is resolved at launch. |
| Cache clear disabled | No cached forecasts exist (count is 0). |

## Architecture

- **UI + logic:** Circuit `Screen`/`Presenter`/UI pattern with primitive, immutable `State` and event-driven actions. Each screen has a `@Preview` (light/dark) with sample state.
- **Data access:** `DevToolsRepository` (implemented by `DevToolsRepositoryImpl`) is the single source of truth for dev-tools operations.
- **Database file helper:** `DevToolsDatabaseHelper` resolves `APP_DATABASE_NAME` (`app.db`), reads size/mtime across WAL sidecars, checkpoints WAL, and exports via MediaStore.
- **Shared UI:** `DevToolsUiUtils.kt` provides `DevToolsScaffold`, `ConfirmActionDialog`, `DataPreviewDialog`, `InfoRow`, `AlertCategoryDropdown`, formatters, and key masking.
- **No schema change:** test-data reset relies on the fact that the portal only ships in internal debug builds; `AlertHistory` keeps its original schema (`alert_id = null` for generated history already avoids FK failures without a migration).
- **Isolation:** all portal code lives in `app/src/internal/java/.../ui/devtools/`; `prod` only has a no-op navigation stub.

### Code organization

```
app/src/internal/java/dev/hossain/weatheralert/ui/devtools/
├── DeveloperPortalScreen.kt        # Hub: build info, stats, grouped tools, cleanup
├── AlertSimulatorScreen.kt         # Presets + custom builder + test alert list
├── HistorySimulatorScreen.kt       # Templates + custom date-range generator + stats/cleanup
├── NotificationTesterScreen.kt     # Diagnostics, test notifications, snooze verification
├── WorkerTesterScreen.kt           # WorkManager Flow observation and controls
├── DatabaseInspectorScreen.kt      # Stats, previews, copy path, export
├── StateManagementScreen.kt        # Preference/API-key editors, cache, resets
├── DevToolsRepository.kt           # Repository contract
├── DevToolsRepositoryImpl.kt       # Repository implementation
├── DevToolsDatabaseHelper.kt       # DB file info + WAL-safe MediaStore export
├── DevToolsUiUtils.kt              # Shared UI components + formatters
└── HistoryStats.kt                 # History statistics model
```

## Testing

- Repository tests: `app/src/testInternal/java/.../ui/devtools/DevToolsRepositoryTest.kt` (covers alerts, fresh-install history generation, history clearing, forecast cache, counts, and city search).
- Utility tests: `DevToolsUiUtilsTest.kt` (masking, formatting, labels).
- Migration coverage: `AppDatabaseMigrationTest` exercises the existing migration chain; no new migration is introduced by the portal.

```bash
./gradlew lintKotlin
./gradlew :app:testInternalDebugUnitTest
./gradlew :app:assembleInternalDebug
./gradlew :app:assembleProdDebug
```

## Security Notes

- API keys are stored in DataStore preferences and only displayed masked (last 4 characters). They are **not** stored in the Room database, so exported database snapshots do not contain API keys.
- Exported DB snapshots are written to shared Downloads (`Downloads/WeatherAlertDevTools/`) via MediaStore; treat them as debug artifacts and delete them after use.
- Developer Portal code is not included in production builds.

## Follow-ups

Future enhancement ideas (weather mocking, time travel/clock control, in-app log viewer, deep-link lab, scenario presets) are tracked in issue [#647](https://github.com/hossain-khan/android-weather-alert/issues/647).
