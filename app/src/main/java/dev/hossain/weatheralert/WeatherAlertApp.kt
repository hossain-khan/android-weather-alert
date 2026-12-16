package dev.hossain.weatheralert

import android.app.Application
import androidx.work.Configuration
import dev.hossain.weatheralert.di.AppGraph
import dev.hossain.weatheralert.notification.createAppNotificationChannel
import dev.hossain.weatheralert.util.CrashlyticsTree
import dev.hossain.weatheralert.work.observeWeatherUpdateIntervalForScheduling
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber

/**
 * Application class for the app with key initializations.
 */
class WeatherAlertApp :
    Application(),
    Configuration.Provider {
    /** Holder reference for the app graph for Component Factory. */
    val appGraph: AppGraph by lazy {
        createGraphFactory<AppGraph.Factory>().create(this)
    }

    /** Application-scoped coroutine scope for one-off background setup work. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // https://developer.android.com/develop/background-work/background-tasks/persistent/configuration/custom-configuration
    override val workManagerConfiguration: Configuration
        get() {
            Timber.i("Setting up custom WorkManager configuration")
            return Configuration
                .Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setWorkerFactory(appGraph.workerFactory)
                .build()
        }

    override fun onCreate() {
        super.onCreate()

        installLoggingTree()

        createAppNotificationChannel(context = this)
        // One ordered, preference-driven scheduling path: reads off the main thread and keeps
        // WorkManager in sync when the user changes the interval.
        applicationScope.observeWeatherUpdateIntervalForScheduling(
            context = this,
            preferencesManager = appGraph.preferencesManager,
        )

        // Debug functions - uncomment to test manually:
        // dev.hossain.weatheralert.notification.debugNotification(context = this)
        // Note: Tap "Snooze 1 day" or "Snooze 1 week" in the notification to test snooze functionality.
        // Then navigate to Alert Details screen to see the Snooze Status UI.

        // Alternative: Use debugSnooze() below to directly snooze without notification interaction:
        // dev.hossain.weatheralert.notification.debugSnooze(context = this, alertId = 1)

        // scheduleOneTimeWeatherAlertWorkerDebug(context = this)
    }

    private fun installLoggingTree() {
        if (BuildConfig.DEBUG) {
            // Plant a debug tree for development builds
            Timber.plant(Timber.DebugTree())
        } else {
            // Plant the custom Crashlytics tree for production builds
            Timber.plant(CrashlyticsTree())
        }
    }
}
