package dev.hossain.weatheralert.deeplinking

import com.google.common.truth.Truth.assertThat
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.PopResult
import com.slack.circuit.runtime.screen.Screen
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import dev.hossain.weatheralert.ui.onboarding.OnboardingScreen
import org.junit.Test

/**
 * A notification tap must open the requested alert without stacking duplicates, must pop back to an
 * alert that is already in the back stack, and must not open alerts before onboarding completes.
 *
 * [peekBackStack] is top-first in Circuit, and `backward()` only moves a saved-state index, so
 * [FakeNavigator] mirrors those contracts instead of making them friendlier than production.
 */
class DeepLinkNavigationTest {
    private val root = CurrentWeatherAlertScreen("root")
    private val alertA = WeatherAlertDetailsScreen(1L)
    private val alertB = WeatherAlertDetailsScreen(2L)

    @Test
    fun `a new destination is pushed`() {
        val navigator = FakeNavigator(topFirst = listOf(root))

        navigator.openDeepLink(alertA)

        assertThat(navigator.peekBackStack()).containsExactly(alertA, root).inOrder()
    }

    @Test
    fun `the destination already visible is not duplicated`() {
        val navigator = FakeNavigator(topFirst = listOf(alertA, root))

        navigator.openDeepLink(alertA)

        assertThat(navigator.peekBackStack()).containsExactly(alertA, root).inOrder()
    }

    @Test
    fun `an existing destination lower in the stack is popped back to`() {
        val navigator = FakeNavigator(topFirst = listOf(alertB, alertA, root))

        navigator.openDeepLink(alertA)

        // Previously the tap was ignored and alert B stayed visible.
        assertThat(navigator.peek()).isEqualTo(alertA)
        assertThat(navigator.peekBackStack()).containsExactly(alertA, root).inOrder()
    }

    @Test
    fun `opening an absent destination keeps the current screen on the stack`() {
        val navigator = FakeNavigator(topFirst = listOf(alertA, root))

        navigator.openDeepLink(alertB)

        // Previously this popped alert A, so Back could no longer return to it.
        assertThat(navigator.peekBackStack()).containsExactly(alertB, alertA, root).inOrder()
    }

    @Test
    fun `popping back to the root keeps the root`() {
        val navigator = FakeNavigator(topFirst = listOf(alertB, alertA, root))

        navigator.openDeepLink(root)

        assertThat(navigator.peekBackStack()).containsExactly(root).inOrder()
    }

    @Test
    fun `a deep link during onboarding is deferred instead of opened`() {
        val navigator = FakeNavigator(topFirst = listOf(OnboardingScreen()))

        navigator.deliverDeepLink(alertA)

        val top = navigator.peek()
        assertThat(top).isInstanceOf(OnboardingScreen::class.java)
        assertThat((top as OnboardingScreen).deepLinkAfterOnboarding).isEqualTo(alertA)
        assertThat(navigator.peekBackStack()).containsExactly(top).inOrder()
    }

    @Test
    fun `a later deep link replaces the deferred destination`() {
        val navigator = FakeNavigator(topFirst = listOf(OnboardingScreen(deepLinkAfterOnboarding = alertA)))

        navigator.deliverDeepLink(alertB)

        assertThat((navigator.peek() as OnboardingScreen).deepLinkAfterOnboarding).isEqualTo(alertB)
    }

    @Test
    fun `repeating the same deferred destination does not reset again`() {
        val navigator = FakeNavigator(topFirst = listOf(OnboardingScreen(deepLinkAfterOnboarding = alertA)))

        navigator.deliverDeepLink(alertA)

        assertThat(navigator.resetRootCalls).isEqualTo(0)
    }

    @Test
    fun `after onboarding the destination opens normally`() {
        val navigator = FakeNavigator(topFirst = listOf(root))

        navigator.deliverDeepLink(alertA)

        assertThat(navigator.peekBackStack()).containsExactly(alertA, root).inOrder()
    }
}

/**
 * Top-first back stack, matching production `NavigatorImpl.peekBackStack()`.
 *
 * `backward()` mirrors `SaveableNavStack.backward()`: it never pops a screen.
 */
private class FakeNavigator(
    topFirst: List<Screen>,
) : Navigator {
    private val stack = topFirst.toMutableList()
    var resetRootCalls = 0
        private set

    override fun goTo(screen: Screen): Boolean = stack.add(0, screen).let { true }

    override fun forward(): Boolean = false

    override fun backward(): Boolean = false

    override fun pop(result: PopResult?): Screen? = if (stack.isEmpty()) null else stack.removeAt(0)

    override fun peek(): Screen? = stack.firstOrNull()

    override fun peekBackStack(): List<Screen> = stack.toList()

    override fun peekNavStack(): Nothing? = null

    override fun resetRoot(
        newRoot: Screen,
        options: Navigator.StateOptions,
    ): List<Screen> {
        resetRootCalls++
        val previous = stack.toList()
        stack.clear()
        stack.add(newRoot)
        return previous
    }
}
