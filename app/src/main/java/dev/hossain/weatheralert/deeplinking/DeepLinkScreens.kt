package dev.hossain.weatheralert.deeplinking

import android.content.Intent
import androidx.core.os.BundleCompat
import com.slack.circuit.runtime.screen.Screen
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen

/**
 * Destination screen carried by a notification deep link, or null when the intent is not a deep
 * link.
 */
internal fun deepLinkDestination(intent: Intent): Screen? {
    val bundle = intent.extras ?: return null
    return BundleCompat.getParcelable(
        bundle,
        BUNDLE_KEY_DEEP_LINK_DESTINATION_SCREEN,
        Screen::class.java,
    )
}

/**
 * Root screen of the app: onboarding for first-time users, the alert list otherwise.
 */
internal fun rootScreen(isOnboardingCompleted: Boolean): Screen =
    if (isOnboardingCompleted) {
        CurrentWeatherAlertScreen("root")
    } else {
        OnboardingScreen
    }

/**
 * Back stack for a cold start: the app root followed by the deep-linked destination.
 *
 * The root respects the onboarding flag; previously every deep link forced the alert list as the
 * root and skipped onboarding entirely.
 *
 * @return null when [intent] has no deep link destination.
 */
internal fun buildDeepLinkedScreens(
    intent: Intent,
    isOnboardingCompleted: Boolean,
): List<Screen>? =
    deepLinkDestination(intent)?.let { destination ->
        listOf(rootScreen(isOnboardingCompleted), destination)
    }
