package dev.hossain.weatheralert.ui.details

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.Alert
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.db.CityForecast
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The details screen is reachable from old notifications; a deleted alert must render a
 * not-found state instead of throwing.
 */
@RunWith(RobolectricTestRunner::class)
class WeatherAlertDetailsPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: AppDatabase
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: WeatherAlertDetailsScreen.State

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
    }

    @Test
    fun `missing alert shows the not-found state and can go back`() {
        present(alertId = 404L)
        composeRule.waitUntil(timeoutMillis = 5_000) { state.isAlertMissing }

        assertThat(state.alertConfig).isNull()
        assertThat(state.cityInfo).isNull()
        assertThat(analytics.screenViews).contains(WeatherAlertDetailsScreen::class)

        composeRule.runOnIdle { state.eventSink(WeatherAlertDetailsScreen.Event.GoBack) }

        assertThat(navigator.popCalls).hasSize(1)
    }

    @Test
    fun `existing alert loads details and analytics survives the nullable lookup`() {
        val alertId = seedAlert()
        present(alertId = alertId)
        composeRule.waitUntil(timeoutMillis = 5_000) { state.alertConfig != null && state.cityForecast != null }

        assertThat(state.alertConfig?.notes).isEqualTo("remember boots")
        assertThat(state.alertNote).isEqualTo("remember boots")
        assertThat(state.cityInfo?.city).isEqualTo("Toronto")
        assertThat(analytics.cityDetails).containsExactly(1L to "Toronto")
    }

    @Test
    fun `delete removes the alert and pops the screen`() {
        val alertId = seedAlert()
        present(alertId = alertId)
        composeRule.waitUntil(timeoutMillis = 5_000) { state.alertConfig != null }

        composeRule.runOnIdle { state.eventSink(WeatherAlertDetailsScreen.Event.DeleteAlert) }
        composeRule.waitUntil(timeoutMillis = 5_000) { navigator.popCalls.isNotEmpty() }

        assertThat(runBlocking { database.alertDao().getAlertWithCity(alertId) }).isNull()
    }

    private fun present(alertId: Long) {
        val presenter =
            WeatherAlertDetailsPresenter(
                navigator = navigator,
                screen = WeatherAlertDetailsScreen(alertId),
                alertDao = database.alertDao(),
                cityForecastDao = database.forecastDao(),
                weatherRepository = UnusedWeatherRepository,
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()
    }

    private fun seedAlert(): Long =
        runBlocking {
            database.cityDao().insertCity(
                City(
                    city = "Toronto",
                    cityName = "Toronto",
                    lat = 43.6532,
                    lng = -79.3832,
                    country = "Canada",
                    iso2 = "CA",
                    iso3 = "CAN",
                    provStateName = "Ontario",
                    capital = null,
                    population = 1_000_000,
                    id = 1L,
                ),
            )
            val alertId =
                database.alertDao().insertAlert(
                    Alert(
                        cityId = 1L,
                        alertCategory = WeatherAlertCategory.SNOW_FALL,
                        threshold = 5f,
                        notes = "remember boots",
                    ),
                )
            database.forecastDao().insertCityForecast(
                CityForecast(
                    alertId = alertId,
                    cityId = 1L,
                    latitude = 43.6532,
                    longitude = -79.3832,
                    dailyCumulativeSnow = 1.0,
                    nextDaySnow = 0.0,
                    dailyCumulativeRain = 0.0,
                    nextDayRain = 0.0,
                    forecastSourceService = WeatherForecastService.OPEN_WEATHER_MAP,
                    hourlyPrecipitation = emptyList(),
                ),
            )
            alertId
        }

    private object UnusedWeatherRepository : WeatherRepository {
        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> = error("Not used by these tests")

        override suspend fun isValidApiKey(
            weatherForecastService: WeatherForecastService,
            apiKey: String,
        ): ApiResult<Boolean, String> = error("Not used by these tests")
    }
}
