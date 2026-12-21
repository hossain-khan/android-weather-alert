# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.20.0] - 2026-12-21

### Added
- Side-by-side **Compare Providers** screen (#645) to compare snowfall and rainfall forecasts from all enabled weather providers for a city, accessible from **User Settings** and **Alert Details**, with parallel on-demand fetching, inline retry/BYO-key recovery, and one-tap provider switching.
- Accessible alert deletion action (#632).

### Changed
- Changing the preferred weather provider in Settings now affects existing alerts on their next check, with WeatherAPI user-provided API key support (#635).
- Upgraded Gradle to `9.6.0` and AGP to `9.5.3` (#643).
- Raised Kover code coverage gate from 50% to 65% and expanded presenter, repository, and worker test coverage (#590, #627, #633, #636, #638, #640, #641, #642).
- Bumped version to `versionCode = 29`, `versionName = "2.20"`.

### Fixed
- Normalized precipitation units (mm), 24-hour cumulative totals, and next-day semantics across weather providers (#604).
- Removed blocking DataStore reads and guarded preference parsing against `IOException`, unknown enums, and invalid intervals (#622, #623, #639).
- Isolated weather-check failures per alert so periodic WorkManager jobs stay healthy (#626).
- Hardened snooze broadcast receiver with atomic updates (#637) and handled deleted alerts gracefully on Alert Details (#625).
- Fixed notification deep-link lifecycle, onboarding flow, and duplicate destinations (#634).
- Rolled back placeholder alerts on failed saves and propagated coroutine cancellation properly (#629).
- Repaired Room migrations without destructive fallback and preserved alert history when deleting alerts (#600, #603).
- Scoped `OkHttpClient` to `AppScope` (#624) and disabled HTTP body logging in release builds (#602).
- Debounced city search (#630), kept reminder notes in remembered presenter state (#628), fixed snackbar priority (#631), and restored failed deletions at their original list index (#603).

## [2.19.0] - 2026-07-25

### Changed
- Maintenance release with version bump (`versionCode = 28`, `versionName = "2.19"`).


### Changed
- Upgraded target SDK (`targetSdk`) to API level 37 (Android 17).
- Audited codebase against Android 17 (API 37) behavior changes, confirming compliance with BAL hardening, Certificate Transparency defaults, native code loading read-only checks, background audio/alarm foreground service rules, RFCOMM BluetoothSocket behavior, and Contacts Provider 2 SQL restrictions.
- Optimized WorkManager initialization in `AndroidManifest.xml` and resolved manifest merger warnings.
- Configured Kotlin compiler arguments (`-Xannotation-default-target=param-property`) for Kotlin 2.2+ constructor annotation compatibility.
- Cleaned up deprecated AGP configuration flags in `gradle.properties`.
