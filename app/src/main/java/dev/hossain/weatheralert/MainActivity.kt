package dev.hossain.weatheralert

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.slack.circuit.backstack.rememberSaveableBackStack
import com.slack.circuit.foundation.Circuit
import com.slack.circuit.foundation.CircuitCompositionLocals
import com.slack.circuit.foundation.NavigableCircuitContent
import com.slack.circuit.foundation.rememberCircuitNavigator
import com.slack.circuit.overlay.ContentWithOverlays
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.sharedelements.SharedElementTransitionLayout
import com.slack.circuitx.gesturenavigation.GestureNavigationDecorationFactory
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.deeplinking.buildDeepLinkedScreens
import dev.hossain.weatheralert.deeplinking.deepLinkDestination
import dev.hossain.weatheralert.deeplinking.rootScreen
import dev.hossain.weatheralert.di.ActivityKey
import dev.hossain.weatheralert.network.NetworkMonitor
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import timber.log.Timber

@ContributesIntoMap(AppScope::class, binding<Activity>())
@ActivityKey(MainActivity::class)
@Inject
class MainActivity
    constructor(
        private val circuit: Circuit,
        private val networkMonitor: NetworkMonitor,
        private val preferencesManager: PreferencesManager,
    ) : ComponentActivity() {
        private lateinit var navigator: Navigator

        /**
         * Deep link received before the composition created the navigator (cold start, recreation).
         * Replayed once the navigator is ready instead of being dropped.
         */
        private var pendingDeepLink: Screen? = null

        @OptIn(ExperimentalSharedTransitionApi::class)
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)

            val action: String? = intent?.action
            val bundle: Bundle? = intent?.extras
            Timber.d("onCreate action: $action, bundle: $bundle, savedInstanceState: $savedInstanceState")

            enableEdgeToEdge()

            setContent {
                val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
                WeatherAlertAppTheme(dimensions = windowSizeClass.windowWidthSizeClass.dimensions()) {
                    // See https://slackhq.github.io/circuit/navigation/
                    val stack: List<Screen> =
                        remember {
                            // One blocking preference read shared by the root screen and deep links.
                            val isOnboardingCompleted = preferencesManager.isOnboardingCompletedSync
                            Timber.d("Onboarding completed: $isOnboardingCompleted")
                            buildDeepLinkedScreens(intent, isOnboardingCompleted)
                                ?: listOf(rootScreen(isOnboardingCompleted))
                        }
                    val backStack = rememberSaveableBackStack(stack)
                    navigator = rememberCircuitNavigator(backStack)

                    LaunchedEffect(navigator) {
                        pendingDeepLink?.let { destination ->
                            pendingDeepLink = null
                            if (!navigator.peekBackStack().contains(destination)) {
                                navigator.goTo(destination)
                            }
                        }
                    }

                    // See https://slackhq.github.io/circuit/circuit-content/
                    CircuitCompositionLocals(circuit) {
                        // See https://slackhq.github.io/circuit/shared-elements/
                        SharedElementTransitionLayout {
                            ContentWithOverlays {
                                NavigableCircuitContent(
                                    navigator = navigator,
                                    backStack = backStack,
                                    decoratorFactory =
                                        remember(navigator) {
                                            GestureNavigationDecorationFactory()
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }

        override fun onStart() {
            super.onStart()
            networkMonitor.startMonitoring()
        }

        override fun onStop() {
            super.onStop()
            networkMonitor.stopMonitoring()
        }

        override fun onNewIntent(intent: Intent) {
            super.onNewIntent(intent)
            // Keep Activity.intent pointing at the latest tap so recreation cannot re-parse a stale
            // destination.
            setIntent(intent)
            Timber.d("onNewIntent received: $intent")
            handleDeepLink(intent)
        }

        private fun handleDeepLink(intent: Intent) {
            val destination = deepLinkDestination(intent) ?: return

            if (!::navigator.isInitialized) {
                // Do not drop the tap: replay it from the composition once the navigator exists.
                Timber.w("Navigator is not initialized yet. Buffering deep link to $destination.")
                pendingDeepLink = destination
                return
            }

            if (navigator.peekBackStack().contains(destination)) {
                Timber.d("Deep link destination $destination is already on the back stack; ignoring.")
                return
            }

            navigator.goTo(destination)
        }
    }
