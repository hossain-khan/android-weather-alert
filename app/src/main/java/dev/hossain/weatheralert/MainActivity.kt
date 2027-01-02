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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.slack.circuit.foundation.Circuit
import com.slack.circuit.foundation.CircuitCompositionLocals
import com.slack.circuit.foundation.NavigableCircuitContent
import com.slack.circuit.foundation.navstack.rememberSaveableNavStack
import com.slack.circuit.foundation.rememberCircuitNavigator
import com.slack.circuit.overlay.ContentWithOverlays
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.Screen
import com.slack.circuit.sharedelements.SharedElementTransitionLayout
import com.slack.circuitx.gesturenavigation.GestureNavigationDecorationFactory
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.deeplinking.deepLinkDestination
import dev.hossain.weatheralert.deeplinking.deliverDeepLink
import dev.hossain.weatheralert.deeplinking.resolveStartScreens
import dev.hossain.weatheralert.di.ActivityKey
import dev.hossain.weatheralert.network.NetworkMonitor
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.ui.theme.dimensions
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.launch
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

        /**
         * Start back stack resolved off the main thread; null while the splash screen is held.
         */
        private val startScreens = mutableStateOf<List<Screen>?>(null)

        @OptIn(ExperimentalSharedTransitionApi::class)
        override fun onCreate(savedInstanceState: Bundle?) {
            val splashScreen = installSplashScreen()
            super.onCreate(savedInstanceState)

            // Hold the splash screen until the onboarding flag has been read from DataStore.
            splashScreen.setKeepOnScreenCondition { startScreens.value == null }
            lifecycleScope.launch {
                startScreens.value = resolveStartScreens(intent, preferencesManager)
            }

            val action: String? = intent?.action
            val bundle: Bundle? = intent?.extras
            Timber.d("onCreate action: $action, bundle: $bundle, savedInstanceState: $savedInstanceState")

            enableEdgeToEdge()

            setContent {
                val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
                WeatherAlertAppTheme(dimensions = windowSizeClass.windowWidthSizeClass.dimensions()) {
                    // The splash screen is still visible until the preference flow has resolved.
                    val stack = startScreens.value ?: return@WeatherAlertAppTheme

                    // See https://slackhq.github.io/circuit/circuit-content/
                    // CircuitCompositionLocals provides the configured CircuitSaver to the nav stack.
                    CircuitCompositionLocals(circuit) {
                        // See https://slackhq.github.io/circuit/navigation/
                        val navStack = rememberSaveableNavStack(stack)
                        navigator = rememberCircuitNavigator(navStack)

                        LaunchedEffect(navigator) {
                            pendingDeepLink?.let { destination ->
                                pendingDeepLink = null
                                navigator.deliverDeepLink(destination)
                            }
                        }

                        // See https://slackhq.github.io/circuit/shared-elements/
                        SharedElementTransitionLayout {
                            ContentWithOverlays {
                                NavigableCircuitContent(
                                    navigator = navigator,
                                    navStack = navStack,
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

            // Opens the alert, or keeps it pending if onboarding is still showing.
            navigator.deliverDeepLink(destination)
        }
    }
