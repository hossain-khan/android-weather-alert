package dev.hossain.weatheralert.deeplinking

import android.content.Intent
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.Screen
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import kotlinx.coroutines.flow.first
import timber.log.Timber

private const val NO_ALERT_ID = -1L

/**
 * Destination screen carried by a notification deep link, or null when the intent is not a deep
 * link.
 */
internal fun deepLinkDestination(intent: Intent): Screen? {
    if (!intent.hasExtra(EXTRA_DEEP_LINK_ALERT_ID)) return null
    val alertId = intent.getLongExtra(EXTRA_DEEP_LINK_ALERT_ID, NO_ALERT_ID)
    return if (alertId != NO_ALERT_ID) WeatherAlertDetailsScreen(alertId) else null
}

/**
 * Root screen of the app: onboarding for first-time users, the alert list otherwise.
 */
internal fun rootScreen(
    isOnboardingCompleted: Boolean,
    deepLinkAfterOnboarding: Screen? = null,
): Screen =
    if (isOnboardingCompleted) {
        CurrentWeatherAlertScreen("root")
    } else {
        OnboardingScreen(deepLinkAfterOnboarding = deepLinkAfterOnboarding)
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
        if (isOnboardingCompleted) {
            listOf(rootScreen(isOnboardingCompleted = true), destination)
        } else {
            // Circuit shows the last screen in the stack, so stacking the destination on top of
            // onboarding would bypass it. Onboarding delivers the destination itself after Skip or
            // Complete, because it also resets the back stack.
            listOf(OnboardingScreen(deepLinkAfterOnboarding = destination))
        }
    }

/**
 * Opens [destination] without stacking a duplicate.
 *
 * If the destination is already on the back stack (for example, the user tapped a notification for
 * alert A while looking at alert B), pop back to the existing entry. Otherwise push it.
 */
internal fun Navigator.openDeepLink(destination: Screen) {
    if (peek() == destination) return

    val stack = peekBackStack()
    if (stack.contains(destination)) {
        // Circuit's peekBackStack() is ordered top-first and backward() only moves a saved-state
        // index, so pop entries until the requested destination is visible. The root is never
        // popped.
        while (peek() != destination && peekBackStack().size > 1) {
            pop()
        }
        return
    }

    // Not in the stack: push it. Popping here would drop the screen the user was on, so Back could
    // no longer return to it.
    goTo(destination)
}

/**
 * Delivers a notification destination, respecting first-run onboarding.
 *
 * While onboarding is on the screen the destination is stored on [OnboardingScreen] instead of
 * being opened: the onboarding presenter resets the back stack on Skip/Complete and then opens the
 * stored destination.
 */
internal fun Navigator.deliverDeepLink(destination: Screen) {
    val onboarding = peekBackStack().filterIsInstance<OnboardingScreen>().firstOrNull()
    if (onboarding != null) {
        if (onboarding.deepLinkAfterOnboarding != destination) {
            resetRoot(OnboardingScreen(deepLinkAfterOnboarding = destination))
        }
        return
    }

    openDeepLink(destination)
}

/**
 * Resolves the cold-start back stack without blocking on DataStore.
 *
 * Used by [MainActivity][dev.hossain.weatheralert.MainActivity] while the splash screen is held.
 */
internal suspend fun resolveStartScreens(
    intent: Intent,
    preferencesManager: PreferencesManager,
): List<Screen> {
    val isOnboardingCompleted = preferencesManager.isOnboardingCompleted.first()
    Timber.d("Onboarding completed: $isOnboardingCompleted")
    return buildDeepLinkedScreens(intent, isOnboardingCompleted)
        ?: listOf(rootScreen(isOnboardingCompleted))
}
