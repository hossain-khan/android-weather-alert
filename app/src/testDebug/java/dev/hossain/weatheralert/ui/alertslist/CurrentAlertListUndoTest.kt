package dev.hossain.weatheralert.ui.alertslist

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.screen.Screen
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.network.NetworkMonitor
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import dev.hossain.weatheralert.util.Analytics
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.reflect.KClass

@RunWith(RobolectricTestRunner::class)
class CurrentAlertListUndoTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: AppDatabase
    private lateinit var delegateDao: AlertDao
    private lateinit var alertDao: FailingDeleteAlertDao
    private lateinit var preferencesManager: PreferencesManager
    private var nextCityId = 8_000_000L
    private lateinit var latestState: CurrentWeatherAlertScreen.State

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        delegateDao = database.alertDao()
        alertDao = FailingDeleteAlertDao(delegateDao)
        preferencesManager = PreferencesManager(context)
    }

    // The presenter's rememberCoroutineScope can still be finishing work when the test ends, so the
    // in-memory database is left for the test process to reclaim instead of being closed here.

    @Test
    fun `a failed delete restores the tile and shows a message`() {
        createAlert(WeatherAlertCategory.SNOW_FALL)
        val presenter = presenter()

        present(presenter)
        val tile = latestState.tiles!!.single()

        alertDao.failDelete = true
        composeRule.runOnIdle { latestState.eventSink(CurrentWeatherAlertScreen.Event.AlertRemoved(tile)) }
        // The delete runs in the presenter's scope; wait for the failure to be surfaced.
        awaitCondition { latestState.userMessage != null }

        // Previously requireNotNull(weatherTiles) / an unguarded restore could crash here.
        assertThat(latestState.tiles).hasSize(1)
        assertThat(latestState.tiles!!.single().alertId).isEqualTo(tile.alertId)
        assertThat(latestState.userMessage).isEqualTo("Couldn't delete alert. Please try again.")
    }

    @Test
    fun `undo after a successful delete restores the tile`() {
        createAlert(WeatherAlertCategory.SNOW_FALL)
        val presenter = presenter()

        present(presenter)
        val tile = latestState.tiles!!.single()

        composeRule.runOnIdle { latestState.eventSink(CurrentWeatherAlertScreen.Event.AlertRemoved(tile)) }
        // The tile is removed optimistically; the undo prompt appears once the DB delete finishes.
        awaitCondition { latestState.recentlyDeletedAlert?.alertId == tile.alertId }
        assertThat(latestState.tiles).isEmpty()

        composeRule.runOnIdle { latestState.eventSink(CurrentWeatherAlertScreen.Event.UndoDelete(tile)) }
        awaitCondition { latestState.tiles?.any { it.alertId == tile.alertId } == true }
        awaitCondition { runBlocking { delegateDao.getAll() }.isNotEmpty() }

        assertThat(latestState.tiles!!.map { it.alertId }).contains(tile.alertId)
        assertThat(runBlocking { delegateDao.getAll() }).hasSize(1)
    }

    @Test
    fun `undo with an out-of-range restore index does not throw`() {
        createAlert(WeatherAlertCategory.SNOW_FALL)
        val presenter = presenter()

        present(presenter)
        val tile = latestState.tiles!!.single()
        // No delete has happened, so the presenter's captured index is still -1. An unclamped
        // insertion would throw IndexOutOfBoundsException here.
        val phantom = tile.copy(alertId = 9_999L, cityInfo = "Phantom")

        composeRule.runOnIdle { latestState.eventSink(CurrentWeatherAlertScreen.Event.UndoDelete(phantom)) }
        awaitCondition { latestState.tiles.orEmpty().size == 2 }

        assertThat(latestState.tiles!!.map { it.alertId }).contains(phantom.alertId)
    }

    /** Waits for state that is produced by the presenter's own coroutines. */
    private fun awaitCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { condition() }
    }

    private fun present(presenter: CurrentWeatherAlertPresenter) {
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides NoOpUriHandler) {
                WeatherAlertAppTheme {
                    latestState = presenter.present()
                }
            }
        }
        // getAlertsWithCities() is a suspending Room query; wait for the tiles it produces.
        awaitCondition { latestState.tiles.orEmpty().isNotEmpty() }
    }

    private fun presenter(): CurrentWeatherAlertPresenter =
        CurrentWeatherAlertPresenter(
            navigator = Navigator.NoOp,
            screen = CurrentWeatherAlertScreen("test"),
            weatherRepository = SuccessWeatherRepository,
            alertDao = alertDao,
            networkMonitor = NetworkMonitor(context),
            analytics = NoOpAnalytics,
            preferencesManager = preferencesManager,
        )

    private fun createAlert(category: WeatherAlertCategory): Long =
        runBlocking {
            val cityId = nextCityId++
            database.cityDao().insertCity(
                City(
                    city = "City $cityId",
                    cityName = "City $cityId",
                    lat = 0.0,
                    lng = 0.0,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = null,
                    capital = null,
                    population = 1_000,
                    id = cityId,
                ),
            )
            database.alertDao().insertAlert(
                Alert(
                    cityId = cityId,
                    alertCategory = category,
                    threshold = 5f,
                ),
            )
        }

    private object NoOpUriHandler : UriHandler {
        override fun openUri(uri: String) = Unit
    }

    private object SuccessWeatherRepository : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))

        override suspend fun getForecastForService(
            weatherForecastService: WeatherForecastService,
            latitude: Double,
            longitude: Double,
        ): ApiResult<AppForecastData, Unit> = error("Not used")

        override suspend fun isValidApiKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): ApiResult<Boolean, String> = error("Not used")
    }

    private object NoOpAnalytics : Analytics {
        override suspend fun logScreenView(circuitScreen: KClass<out Screen>) = Unit

        override suspend fun logWorkerJob(
            interval: Long,
            alertsCount: Long,
        ) = Unit

        override suspend fun logWorkSuccess() = Unit

        override suspend fun logWorkFailed(
            weatherForecastService: WeatherForecastService,
            errorCode: Long,
        ) = Unit

        override suspend fun logCityDetails(
            cityId: Long,
            cityName: String,
        ) = Unit

        override suspend fun logAddServiceApiKey(
            weatherForecastService: WeatherForecastService,
            isApiKeyAdded: Boolean,
            initiatedFromApiError: Boolean,
        ) = Unit

        override fun logSendFeedback() = Unit

        override fun logViewTutorial(isComplete: Boolean) = Unit

        override fun logViewServiceExternalUrl(weatherForecastService: WeatherForecastService) = Unit
    }
}

private class FailingDeleteAlertDao(
    private val delegate: AlertDao,
) : AlertDao by delegate {
    var failDelete = false

    override suspend fun deleteAlertById(alertId: Long) {
        if (failDelete) throw IllegalStateException("delete failed")
        delegate.deleteAlertById(alertId)
    }
}
