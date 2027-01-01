package dev.hossain.weatheralert.ui.addalert

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.slack.eithernet.ApiResult
import dev.hossain.weatheralert.data.PreferencesManager
import dev.hossain.weatheralert.data.SaveAlertUseCase
import dev.hossain.weatheralert.data.WeatherRepository
import dev.hossain.weatheralert.datamodel.AppForecastData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.City
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.addapikey.BringYourOwnApiKeyScreen
import dev.hossain.weatheralert.ui.settings.UserSettingsScreen
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AddWeatherAlertPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: AddNewWeatherAlertScreen.State
    private lateinit var city: City

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(context.cacheDir, "add-alert-${System.nanoTime()}.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        city =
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
                population = 2_794_356,
                id = 1L,
            )
        runBlocking { database.cityDao().insertCity(city) }
        navigator = RecordingNavigator()
        analytics = RecordingAnalytics()
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        database.close()
    }

    @Test
    fun `save without a selected city asks the user to pick one`() {
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        send(AddNewWeatherAlertScreen.Event.SaveSettingsClicked(WeatherAlertCategory.SNOW_FALL, 5f, 10f))
        awaitState { it.snackbarData != null }

        assertThat(state.snackbarData?.message).isEqualTo("Please pick a city from the suggestions first.")
        assertThat(state.isApiCallInProgress).isFalse()
        assertThat(state.isAllInputValid).isTrue()
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()
    }

    @Test
    fun `saving a valid city persists the alert with notes and thresholds then pops`() {
        val repository = ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList())))
        present(repository)
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        send(
            AddNewWeatherAlertScreen.Event.SnowThresholdChanged(7.5f),
            AddNewWeatherAlertScreen.Event.RainThresholdChanged(12.5f),
            AddNewWeatherAlertScreen.Event.OnReminderNotesUpdated("Bring boots"),
            AddNewWeatherAlertScreen.Event.OnCitySelected(city),
        )
        awaitState { it.isAllInputValid }
        assertThat(state.snowThreshold).isEqualTo(7.5f)
        assertThat(state.rainThreshold).isEqualTo(12.5f)
        assertThat(state.reminderNotes).isEqualTo("Bring boots")

        send(AddNewWeatherAlertScreen.Event.SaveSettingsClicked(WeatherAlertCategory.SNOW_FALL, 7.5f, 12.5f))
        composeRule.waitUntil(timeoutMillis = 5_000) { navigator.popCalls.isNotEmpty() }

        val alerts = runBlocking { database.alertDao().getAll() }
        assertThat(alerts).hasSize(1)
        assertThat(alerts.single().notes).isEqualTo("Bring boots")
        assertThat(alerts.single().threshold).isEqualTo(7.5f)
        assertThat(alerts.single().alertCategory).isEqualTo(WeatherAlertCategory.SNOW_FALL)
        assertThat(repository.requestedAlertIds).hasSize(1)
    }

    @Test
    fun `http 401 failure rolls back and offers to add an api key`() {
        runBlocking { preferencesManager.savePreferredWeatherService(WeatherForecastService.OPEN_WEATHER_MAP) }
        present(ScriptedRepository(ApiResult.httpFailure(401)))
        awaitState { it.selectedApiService == WeatherForecastService.OPEN_WEATHER_MAP }

        selectCityAndSave()

        awaitState { it.snackbarData != null }
        assertThat(state.snackbarData?.message).contains("add your own API key")
        assertThat(state.snackbarData?.actionLabel).isEqualTo("Add Key")
        assertThat(state.isApiCallInProgress).isFalse()
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()

        composeRule.runOnIdle { state.snackbarData?.action?.invoke() }

        assertThat(navigator.goToCalls)
            .containsExactly(
                BringYourOwnApiKeyScreen(
                    weatherApiService = WeatherForecastService.OPEN_WEATHER_MAP,
                    isOriginatedFromError = true,
                ),
            )
    }

    @Test
    fun `api failure rolls back and shows the generic save error`() {
        present(ScriptedRepository(ApiResult.apiFailure()))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        selectCityAndSave()

        awaitState { it.snackbarData != null }
        assertThat(state.snackbarData?.message).isEqualTo("Failed to save alert settings. Please try again later.")
        assertThat(state.isApiCallInProgress).isFalse()
        assertThat(state.isAllInputValid).isTrue()
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()
    }

    @Test
    fun `network failure rolls back and shows the network message`() {
        present(ScriptedRepository(ApiResult.networkFailure(java.io.IOException("offline"))))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        selectCityAndSave()

        awaitState { it.snackbarData != null }
        assertThat(state.snackbarData?.message).isEqualTo("Network error. Please check your internet connection.")
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()
    }

    @Test
    fun `unknown failure rolls back and shows the generic message`() {
        present(ScriptedRepository(ApiResult.unknownFailure(IllegalStateException("bad payload"))))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        selectCityAndSave()

        awaitState { it.snackbarData != null }
        assertThat(state.snackbarData?.message).isEqualTo("Failed to save alert settings. Please try again later.")
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()
    }

    @Test
    fun `unexpected exception rolls back and restores the form`() {
        present(ScriptedRepository(error = IllegalStateException("boom")))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        selectCityAndSave()

        awaitState { it.snackbarData != null }
        assertThat(state.snackbarData?.message).isEqualTo("Failed to save alert settings. Please try again later.")
        assertThat(state.isApiCallInProgress).isFalse()
        assertThat(state.isAllInputValid).isTrue()
        assertThat(runBlocking { database.alertDao().getAll() }).isEmpty()
    }

    @Test
    fun `city search updates suggestions`() {
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))

        send(AddNewWeatherAlertScreen.Event.SearchQueryChanged("Tor"))
        composeRule.waitUntil(timeoutMillis = 3_000) { state.citySuggestions.isNotEmpty() }

        assertThat(state.citySuggestions.first().city).isEqualTo("Toronto")
    }

    @Test
    fun `navigation events go back and open settings from service picker`() {
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))

        send(AddNewWeatherAlertScreen.Event.ForecastServiceIconClicked)
        awaitState { it.showServicePickerSheet }

        send(AddNewWeatherAlertScreen.Event.OpenSettingsFromPicker)
        awaitState { !it.showServicePickerSheet }

        send(AddNewWeatherAlertScreen.Event.GoBack)

        assertThat(navigator.goToCalls).containsExactly(UserSettingsScreen)
        assertThat(navigator.popCalls).hasSize(1)
    }

    @Test
    fun `selecting a service from picker closes sheet and updates preference`() {
        present(ScriptedRepository(ApiResult.success(AppForecastData(hourlyPrecipitation = emptyList()))))
        awaitState { it.selectedApiService == WeatherForecastService.WEATHER_API }

        send(AddNewWeatherAlertScreen.Event.ForecastServiceIconClicked)
        awaitState { it.showServicePickerSheet }

        send(AddNewWeatherAlertScreen.Event.ForecastServiceSelected(WeatherForecastService.VISUAL_CROSSING))
        awaitState {
            !it.showServicePickerSheet && it.selectedApiService == WeatherForecastService.VISUAL_CROSSING
        }
    }

    private fun selectCityAndSave() {
        send(AddNewWeatherAlertScreen.Event.OnCitySelected(city))
        awaitState { it.isAllInputValid }
        send(
            AddNewWeatherAlertScreen.Event.SaveSettingsClicked(
                selectedAlertType = WeatherAlertCategory.SNOW_FALL,
                snowThreshold = 5f,
                rainThreshold = 10f,
            ),
        )
    }

    private fun present(repository: WeatherRepository) {
        val presenter =
            AddWeatherAlertPresenter(
                navigator = navigator,
                preferencesManager = preferencesManager,
                cityDao = database.cityDao(),
                saveAlertUseCase = SaveAlertUseCase(database.alertDao(), repository),
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
        composeRule.waitForIdle()
    }

    private fun send(vararg events: AddNewWeatherAlertScreen.Event) {
        composeRule.runOnIdle { events.forEach { state.eventSink(it) } }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun awaitState(predicate: (AddNewWeatherAlertScreen.State) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { predicate(state) }
    }

    private class ScriptedRepository(
        private val result: ApiResult<AppForecastData, Unit>? = null,
        private val error: Exception? = null,
    ) : WeatherRepository {
        val requestedAlertIds = mutableListOf<Long>()

        override suspend fun getDailyForecast(
            alertId: Long,
            cityId: Long,
            latitude: Double,
            longitude: Double,
            skipCache: Boolean,
        ): ApiResult<AppForecastData, Unit> {
            requestedAlertIds += alertId
            error?.let { throw it }
            return requireNotNull(result)
        }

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
}
