# Release Notes for Google Play

### Release Checklist
- [ ] Update version code and name in `app/build.gradle.kts`.
- [ ] Update `release-notes.md` with release notes.
- [ ] Check `local.properties` for correct and API keys.
- [ ] Run release APK build and test.
- [ ] Upload and test release APK via [Firebase Test Lab](https://console.firebase.google.com/project/weather-alert-android/testlab).

-----------------------------------------------------------------------------


## Weather Alert v2.X

### What's new
* Update libraries and dependencies to latest available versions
* Minor bug fixes and stability improvements

## Weather Alert v2.24.1

### What's new
* Improved keyboard (IME) handling on text-input screens (**Configure Alerts**, **Your API Key**, **Compare Providers**, and **Alert Details** notes) with edge-to-edge `adjustResize` support.
* Migrated responsive screen spacing and alert swipe-to-dismiss to modern `WindowSizeClass` and Material 3 APIs, resolving all remaining release build deprecation warnings.

## Weather Alert v2.24

### What's new
* Upgraded core architecture libraries (Circuit 0.40.0 and Metro 1.6.1) with compiler-plugin code generation and modern `NavStack` navigation.
* Migrated screen state persistence to `@CircuitSerializable` with kotlinx-serialization for more reliable navigation state restoration across rotations and process restarts.
* Simplified notification deep links to pass alert IDs directly instead of serialized screen objects.

## Weather Alert v2.23

### What's new
* Added actionable Home screen warning banners when notifications are turned off or when background weather checks fail (such as API key or quota issues), with smooth slide/fade transitions and quick links to **Enable**, **Dismiss**, or **Settings**.
* Added human-friendly centimetre and inch equivalents beneath the Snowfall and Rainfall threshold sliders (e.g., `20.0 mm` → `≈ 2.0 cm • 0.8 in`) while keeping consistent millimetre tracking under the hood.
* Replaced the `"Turn on notification?"` switch on **Configure Alerts** with a clear app-level notification permission status card.
* Updated README and project documentation to reflect Visual Crossing and current features.

## Weather Alert v2.22

### What's new
* Enabled R8 code optimization, obfuscation, and resource shrinking for release builds—reducing uncompressed DEX size by ~85% (38.6 MB → 5.82 MB) and significantly improving app size and memory usage.
* Added Crashlytics deobfuscation mapping support and targeted keep rules to ensure reliable network parsing and offline forecast caching.

## Weather Alert v2.21.1

### What's new
* Simplified the **Forecast data source** picker bottom sheet with cleaner single-line provider rows (name + larger logo) and removed verbose API-key setup descriptions.
* Improved spacing and single-line layout for the **Source** footer on alert list cards.

## Weather Alert v2.21

### What's new
* Added **Visual Crossing** as a new global weather forecast provider with hourly rain and snow forecasts, light/dark mode logo support, side-by-side comparison, and custom API key support.
* Improved the **Forecast data source** selector on **Configure Alerts** with a full-width Material 3 card and an inline bottom-sheet picker so you can switch weather providers without leaving the form.
* Developer Portal reliability, UX, and documentation improvements, plus higher automated test coverage gates.

## Weather Alert v2.20

### What's new
* New **Compare Providers** screen: compare snow and rain forecasts across OpenWeather, Tomorrow.io, Open-Meteo, and WeatherAPI side by side for any city—accessible from both **User Settings** and **Alert Details**.
* Changing the forecast provider in Settings now takes effect for existing alerts, and WeatherAPI supports adding your own API key when the built-in key is rate limited.
* Fixed inconsistent precipitation units and next-day handling across providers. Snow and rain thresholds are now interpreted consistently in millimetres, so existing alerts may behave differently after upgrading.
* Major reliability improvements: isolated per-alert background check failures, non-blocking preference loading with retry handling, safer snooze/deep-link handling, preserved alert history when deleting alerts, and repaired database migrations.
* Added accessible alert deletion action, debounced city search, preserved reminder notes while editing, and improved error snackbar behavior.
* Update libraries and build tools (Gradle 9.6.0, AGP 9.5.3) and minor stability improvements.

## Weather Alert v2.19

### What's new
* Update libraries and dependencies to latest available versions
* Minor bug fixes and stability improvements

## Weather Alert v2.18

### What's new
* Upgraded app to target Android 17 (API Level 37) and audited full compliance with Android 17 behavior changes.
* Optimized WorkManager manifest initializers and resolved manifest merger warnings.
* Configured Kotlin 2.2+ constructor annotation property target compatibility.
* Fixed build configuration warnings and improved stability.

## Weather Alert v2.17

### What's new
* Updated app to target Android 17 (API Level 37).
* Added adaptive edge-to-edge support across all screens with proper status/navigation bar and IME insets.
* Resolved Google Play Console outdated SDK warning by upgrading the fragment dependency to v1.8.9.
* Upgraded core dependencies (Compose BOM to 2026.06.01, Core-KTX to 1.19.0, Lifecycle to 2.11.0, KSP to 2.3.9, Circuit to 0.34.0, Metro to 1.3.0).
* Fixed a bug where onboarding completion state was not properly saved due to coroutine scope cancellation during navigation.

## Weather Alert v2.16

### What's new
* Updated Android Gradle Plugin (AGP) and Gradle to latest versions
* Updated library dependencies to latest available versions
* Fixed Gradle warnings and improved build configuration
* Infrastructure and tooling improvements for better build stability

## Weather Alert v2.15

### What's new
* Fixed API key missing issue from prod build using CI workflow

## Weather Alert v2.14

### What's new
* Added a new Developer Portal with tools for exploring app state, testing alerts, notifications, and WorkManager behavior.
* Added an Alert Simulator, Notification Tester, WorkManager Tester, Database Inspector, and Alert History Simulator to improve debugging and development workflows.
* Updated Developer Portal documentation and improved dev tooling with clearer documentation, KDoc fixes, and shared utility refactors.
* Updated CI and build tooling including GitHub Actions versions, Kover version, and release workflow fixes for keystore path handling.
* Fixed prod variant build issues and optimized repository operations with transaction and SQL aggregation improvements.

## Weather Alert v2.13

### What's new
* Added keystore verification workflow for improved security
* Security enhancements with proper permissions and credential masking
* Updated alert history screen improvements
* Minor bug fixes and stability improvements

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.12

### What's new
* Improved swipe-to-dismiss sensitivity on alert list to prevent accidental deletions
* Enhanced Credits screen with visual dividers between sections
* Minor UX improvements and code optimizations

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.11

### What's new
* Added historical weather alerts
* Added last updated timestamp to alert list screen

## Weather Alert v2.10

### What's new
* Added new onboarding experience 📝
* Added option to snooze notification 🔔
* App now targets Android 16 (Baklava)
* Updated to latest Kotlin 2.2.21
* Maintenance release with updated libraries and dependencies.

## Weather Alert v2.9

### What's new
* Updated to latest Kotlin 2.2
* Updated DI framework to 🚇 Metro
* Maintenance release with updated libraries and dependencies.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.8

### What's new
* Maintenance release with updated libraries and dependencies.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.7

### What's new
* 🆕 Updated the alert list to include the forecast source for each alert.
* 🆕 Fixed a bug where the next day forecast was incorrect when using the OpenWeatherMap API.
* Fixed issue where refreshing forecast would replace previously used weather data sources.
* Added new weather data sources for improved forecast accuracy and reliability.
* Added the ability to set multiple alerts for the same city using different weather data sources.
* Added pull-to-refresh functionality for forecast data on the alert details screen.
* Improved analytics tracking for better insights into app usage to improve UX.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.6

### What's new
* 🆕 Fixed a bug with next day forecast was wrong using Open Weather Map API
* Fixed a crash when pressing back from modern devices
* Fixed issue where refreshing forecast would replace previously used weather data sources.
* Added new weather data sources for improved forecast accuracy and reliability.
* Added the ability to set multiple alerts for the same city using different weather data sources.
* Added pull-to-refresh functionality for forecast data on the alert details screen.
* Improved analytics tracking for better insights into app usage to improve UX.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.5

### What's new
* 🆕 Fixed a crash when pressing back from modern devices
* Fixed issue where refreshing forecast would replace previously used weather data sources.
* Added new weather data sources for improved forecast accuracy and reliability.
* Added the ability to set multiple alerts for the same city using different weather data sources.
* Added pull-to-refresh functionality for forecast data on the alert details screen.
* Improved analytics tracking for better insights into app usage to improve UX.

💬 Feedback and comments are welcome via Google Play.


## Weather Alert v2.4   

### What's new
* Fixed issue where refreshing forecast would replace previously used weather data sources.
* Added new weather data sources for improved forecast accuracy and reliability.
* Added the ability to set multiple alerts for the same city using different weather data sources.
* Added pull-to-refresh functionality for forecast data on the alert details screen.
* Improved analytics tracking for better insights into app usage to improve UX.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.3   

### What's new
* Added new weather data sources for improved forecast accuracy and reliability.
* Added the ability to set multiple alerts for the same city using different weather data sources.
* Added pull-to-refresh functionality for forecast data on the alert details screen.
* Fixed issues with database migration, and forecast data inconsistencies for the same city.

💬 Feedback and comments are welcome via Google Play.

## Weather Alert v2.2

### What's new
* Added 24-hour forecast visualization for better data insights.
* Added pull-to-refresh forecast data from the alert details screen.
* Added a new "About App" screen and a "Learn More" bottom sheet for an enhanced educational experience.
* New Credits Screen with proper attribution to external resources.
* Minor code cleanup, UX improvements, libraries and dependencies updates, and refined API key handling.

## Weather Alert v2.1

### What's new
* Added pull-to-refresh forecast data from the alert details screen.
* Added Deep Linking support to navigate directly city details screen from notification.
* Added a new "About App" screen and a "Learn More" bottom sheet for an enhanced educational experience.
* New Credits Screen with proper attribution to external resources.
* Minor code cleanup, added sample data for testing, and refined API key handling.
* Updated libraries and dependencies for improved performance and stability.

## Weather Alert v2.0

### What's new
* Added Deep Linking support to navigate directly city details screen from notification.
* Added a new "About App" screen and a "Learn More" bottom sheet for an enhanced educational experience.
* New Credits Screen with proper attribution to external resources.
* Minor code cleanup, added sample data for testing, and refined API key handling.
* Version bumped to 2.0 for a polished and more feature-rich release.

## Weather Alert v1.6

### What's new
* Introducing the "Undo Delete Alert" feature for easier alert management.
* Enhanced user experience with a city selection indicator
* Added a new adaptive library utilizing WindowSizeClass for better layout responsiveness.
* Fixed issues related to API key exhaustion and enhanced error handling for weather services.
* Minor UI improvements and usability tweaks for a smoother app experience.
* Expanded analytics to provide deeper insights into app usage and worker performance.
* Reduced APK size by 20% by removing the Material Icon Extended library.


## Weather Alert v1.5

### What's new
* Introducing the "Undo Delete Alert" feature for easier alert management.
* Enhanced user experience with a city selection indicator
* Added a new adaptive library utilizing WindowSizeClass for better layout responsiveness.
* Fixed issues related to API key exhaustion and enhanced error handling for weather services.
* Minor UI improvements and usability tweaks for a smoother app experience.

## Weather Alert v1.4

### What's new
Initial release: A simple, focused weather alert app!

* Support for OpenWeatherMap and Tomorrow.io APIs.
* Add your own API key for reliable weather data.
* Get notified about weather alerts based on your configuration
* Support for configuring update frequency
* Fixed inconsistency between current screen and details screen


## Weather Alert v1.3

### What's new
Initial release: A simple, focused weather alert app!

* Support for OpenWeatherMap and Tomorrow.io APIs.
* Add your own API key for reliable weather data.
* Get notified about weather alerts based on your configuration
