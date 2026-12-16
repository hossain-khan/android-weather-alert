package dev.hossain.weatheralert.ui.history

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.db.AlertHistory
import dev.hossain.weatheralert.db.AlertHistoryDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.test.RecordingAnalytics
import dev.hossain.weatheralert.test.RecordingNavigator
import dev.hossain.weatheralert.ui.theme.WeatherAlertAppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AlertHistoryPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: AppDatabase
    private lateinit var navigator: RecordingNavigator
    private lateinit var analytics: RecordingAnalytics
    private lateinit var state: AlertHistoryScreen.State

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
    fun `loads only history from the last 30 days`() {
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1),
            cityName = "Toronto",
            category = WeatherAlertCategory.SNOW_FALL,
        )
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(40),
            cityName = "Old City",
            category = WeatherAlertCategory.RAIN_FALL,
        )

        present()
        awaitLoaded()

        assertThat(state.historyItems).hasSize(1)
        assertThat(state.historyItems!!.single().cityName).isEqualTo("Toronto")
        assertThat(state.uniqueLocations).containsExactly("Toronto")
        assertThat(analytics.screenViews).contains(AlertHistoryScreen::class)
    }

    @Test
    fun `filters by alert type and location and clears filters`() {
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2),
            cityName = "Toronto",
            category = WeatherAlertCategory.SNOW_FALL,
        )
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(3),
            cityName = "Toronto",
            category = WeatherAlertCategory.RAIN_FALL,
        )
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(4),
            cityName = "Ottawa",
            category = WeatherAlertCategory.SNOW_FALL,
        )
        present()
        awaitLoaded()
        assertThat(state.historyItems).hasSize(3)
        assertThat(state.uniqueLocations).containsExactly("Ottawa", "Toronto").inOrder()

        send(AlertHistoryScreen.Event.FilterByAlertType(WeatherAlertCategory.SNOW_FALL))
        awaitState { it.historyItems?.size == 2 }

        send(AlertHistoryScreen.Event.FilterByLocation("Toronto"))
        awaitState { it.historyItems?.size == 1 }
        assertThat(state.historyItems!!.single().cityName).isEqualTo("Toronto")

        send(AlertHistoryScreen.Event.ShowFilterOptions)
        awaitState { it.showFilterSheet }

        send(AlertHistoryScreen.Event.ClearFilters)
        awaitState { it.historyItems?.size == 3 }

        send(AlertHistoryScreen.Event.GoBack)
        assertThat(navigator.popCalls).hasSize(1)
    }

    @Test
    fun `clear all history requires confirmation and clears the database`() {
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1),
            cityName = "Toronto",
            category = WeatherAlertCategory.SNOW_FALL,
        )
        present()
        awaitLoaded()

        send(AlertHistoryScreen.Event.ClearAllHistory)
        awaitState { it.showClearConfirmDialog }
        send(AlertHistoryScreen.Event.DismissClearDialog)
        awaitState { !it.showClearConfirmDialog }

        send(AlertHistoryScreen.Event.ClearAllHistory)
        awaitState { it.showClearConfirmDialog }
        send(AlertHistoryScreen.Event.ConfirmClearHistory)
        awaitState { !it.showClearConfirmDialog && it.historyItems?.isEmpty() == true }

        assertThat(runBlocking { database.alertHistoryDao().getTotalCount() }).isEqualTo(0)
    }

    @Test
    fun `dao failure surfaces an error message`() {
        val failingDao =
            object : AlertHistoryDao by database.alertHistoryDao() {
                override suspend fun getHistorySince(startTime: Long): List<AlertHistory> = throw IllegalStateException("database broken")
            }
        present(failingDao)
        awaitState { !it.isLoading && it.errorMessage != null }

        assertThat(state.errorMessage).isEqualTo("Failed to load alert history: database broken")
        assertThat(state.historyItems).isNull()
    }

    @Test
    fun `export writes a csv file with escaped values`() {
        insertHistory(
            triggeredAt = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1),
            cityName = "Toronto \"North\"",
            category = WeatherAlertCategory.SNOW_FALL,
        )
        present()
        awaitLoaded()

        send(AlertHistoryScreen.Event.ExportHistory)
        val exportsDir = File(context.cacheDir, "exports")
        // Wait for the CSV writer to finish, not just for the file to appear.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            exportsDir.listFiles()?.any { file ->
                file.name.endsWith(".csv") &&
                    runCatching { file.readText() }.getOrDefault("").let { content ->
                        content.startsWith("Date,City") && content.contains("Toronto")
                    }
            } == true
        }

        val csv = exportsDir.listFiles()!!.first { it.name.endsWith(".csv") }.readText()
        assertThat(csv).startsWith("Date,City,Alert Type,Weather Value,Threshold,Unit\n")
        assertThat(csv).contains("\"Toronto \"\"North\"\"\"")
        assertThat(csv).contains("\"${WeatherAlertCategory.SNOW_FALL.label}\"")
    }

    private fun insertHistory(
        triggeredAt: Long,
        cityName: String,
        category: WeatherAlertCategory,
    ): Long =
        runBlocking {
            database.alertHistoryDao().insert(
                AlertHistory(
                    alertId = null,
                    triggeredAt = triggeredAt,
                    weatherValue = 3.5,
                    thresholdValue = 2.0f,
                    cityName = cityName,
                    alertCategory = category,
                ),
            )
        }

    private fun present(dao: AlertHistoryDao = database.alertHistoryDao()) {
        val presenter =
            AlertHistoryPresenter(
                navigator = navigator,
                alertHistoryDao = dao,
                analytics = analytics,
            )
        composeRule.setContent {
            WeatherAlertAppTheme {
                state = presenter.present()
            }
        }
    }

    private fun send(event: AlertHistoryScreen.Event) {
        composeRule.runOnIdle { state.eventSink(event) }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun awaitLoaded() {
        awaitState { !it.isLoading && it.historyItems != null }
    }

    private fun awaitState(predicate: (AlertHistoryScreen.State) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { predicate(state) }
    }
}
