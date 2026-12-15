package dev.hossain.weatheralert.deeplinking

import com.google.common.truth.Truth.assertThat
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.PopResult
import com.slack.circuit.runtime.screen.Screen
import dev.hossain.weatheralert.ui.alertslist.CurrentWeatherAlertScreen
import dev.hossain.weatheralert.ui.details.WeatherAlertDetailsScreen
import org.junit.Test

/**
 * A notification tap must open the requested alert without stacking duplicates, and must pop back
 * to an alert that is already in the back stack.
 */
class DeepLinkNavigationTest {
    private val root = CurrentWeatherAlertScreen("root")
    private val alertA = WeatherAlertDetailsScreen(1L)
    private val alertB = WeatherAlertDetailsScreen(2L)

    @Test
    fun `a new destination is pushed`() {
        val navigator = FakeNavigator(listOf(root))

        navigator.openDeepLink(alertA)

        assertThat(navigator.peekBackStack()).containsExactly(root, alertA).inOrder()
    }

    @Test
    fun `the destination already on top is not duplicated`() {
        val navigator = FakeNavigator(listOf(root, alertA))

        navigator.openDeepLink(alertA)

        assertThat(navigator.peekBackStack()).containsExactly(root, alertA).inOrder()
    }

    @Test
    fun `an existing destination lower in the stack is popped back to`() {
        val navigator = FakeNavigator(listOf(root, alertA, alertB))

        navigator.openDeepLink(alertA)

        // Previously the tap was ignored and alert B stayed visible.
        assertThat(navigator.peekBackStack()).containsExactly(root, alertA).inOrder()
    }

    @Test
    fun `popping back to the root keeps the root`() {
        val navigator = FakeNavigator(listOf(root, alertA, alertB))

        navigator.openDeepLink(root)

        assertThat(navigator.peekBackStack()).containsExactly(root).inOrder()
    }
}

private class FakeNavigator(
    initialStack: List<Screen>,
) : Navigator {
    private val stack = initialStack.toMutableList()

    override fun goTo(screen: Screen): Boolean = stack.add(screen)

    override fun forward(): Boolean = false

    override fun backward(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    override fun pop(result: PopResult?): Screen? = if (stack.isEmpty()) null else stack.removeAt(stack.lastIndex)

    override fun peek(): Screen? = stack.lastOrNull()

    override fun peekBackStack(): List<Screen> = stack.toList()

    override fun peekNavStack(): Nothing? = null

    override fun resetRoot(
        newRoot: Screen,
        options: Navigator.StateOptions,
    ): List<Screen> {
        val previous = stack.toList()
        stack.clear()
        stack.add(newRoot)
        return previous
    }
}
