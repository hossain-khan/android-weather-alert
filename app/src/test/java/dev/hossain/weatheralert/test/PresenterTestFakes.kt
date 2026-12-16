package dev.hossain.weatheralert.test

import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.PopResult
import com.slack.circuit.runtime.screen.Screen
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.util.Analytics
import kotlin.reflect.KClass

/**
 * Minimal [Navigator] that records calls and mirrors Circuit's top-first back stack contract.
 */
internal class RecordingNavigator(
    initialTopFirst: List<Screen> = emptyList(),
) : Navigator {
    private val stack = initialTopFirst.toMutableList()
    val goToCalls = mutableListOf<Screen>()
    val popCalls = mutableListOf<Screen?>()
    val resetRootCalls = mutableListOf<Screen>()

    override fun goTo(screen: Screen): Boolean {
        goToCalls += screen
        stack.add(0, screen)
        return true
    }

    override fun forward(): Boolean = false

    override fun backward(): Boolean = false

    override fun pop(result: PopResult?): Screen? {
        val popped = stack.removeFirstOrNull()
        popCalls += popped
        return popped
    }

    override fun peek(): Screen? = stack.firstOrNull()

    override fun peekBackStack(): List<Screen> = stack.toList()

    override fun peekNavStack(): Nothing? = null

    override fun resetRoot(
        newRoot: Screen,
        options: Navigator.StateOptions,
    ): List<Screen> {
        resetRootCalls += newRoot
        val previous = stack.toList()
        stack.clear()
        stack.add(newRoot)
        return previous
    }
}

/**
 * No-op [Analytics] for presenter tests that only care about state and navigation.
 */
internal class RecordingAnalytics : Analytics {
    val screenViews = mutableListOf<KClass<out Screen>>()
    val tutorials = mutableListOf<Boolean>()
    val workerFailures = mutableListOf<Pair<WeatherForecastService, Long>>()
    var workerJobs = 0
    var workerSuccesses = 0
    var cityDetails = mutableListOf<Pair<Long, String>>()
    val serviceUrls = mutableListOf<WeatherForecastService>()
    var sendFeedbackCount = 0

    override suspend fun logScreenView(circuitScreen: KClass<out Screen>) {
        screenViews += circuitScreen
    }

    override suspend fun logWorkerJob(
        interval: Long,
        alertsCount: Long,
    ) {
        workerJobs++
    }

    override suspend fun logWorkSuccess() {
        workerSuccesses++
    }

    override suspend fun logWorkFailed(
        weatherForecastService: WeatherForecastService,
        errorCode: Long,
    ) {
        workerFailures += weatherForecastService to errorCode
    }

    override suspend fun logCityDetails(
        cityId: Long,
        cityName: String,
    ) {
        cityDetails += cityId to cityName
    }

    override suspend fun logAddServiceApiKey(
        weatherForecastService: WeatherForecastService,
        isApiKeyAdded: Boolean,
        initiatedFromApiError: Boolean,
    ) = Unit

    override fun logSendFeedback() {
        sendFeedbackCount++
    }

    override fun logViewTutorial(isComplete: Boolean) {
        tutorials += isComplete
    }

    override fun logViewServiceExternalUrl(weatherForecastService: WeatherForecastService) {
        serviceUrls += weatherForecastService
    }
}
