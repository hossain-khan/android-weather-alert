package dev.hossain.weatheralert.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import dev.hossain.weatheralert.di.buildAppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies [AlertDao.getAlertWithCity] behaviour that the details screen relies on.
 *
 * The details screen is reachable from a notification deep link, so the alert may have been
 * deleted on another device or in an earlier session by the time the screen opens.
 */
@RunWith(RobolectricTestRunner::class)
class AlertDaoTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "alert-dao-test-${System.nanoTime()}.db"
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        database = buildAppDatabase(context, databaseName)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `getAlertWithCity returns the alert and its city`() =
        runBlocking {
            val cityId = insertTestCity()
            val alertId =
                database.alertDao().insertAlert(
                    Alert(
                        cityId = cityId,
                        alertCategory = WeatherAlertCategory.SNOW_FALL,
                        threshold = 5.0f,
                        notes = "dao test",
                    ),
                )

            val userCityAlert = database.alertDao().getAlertWithCity(alertId)

            assertThat(userCityAlert).isNotNull()
            assertThat(userCityAlert!!.alert.id).isEqualTo(alertId)
            assertThat(userCityAlert.city.id).isEqualTo(cityId)
        }

    @Test
    fun `getAlertWithCity returns null after the alert is deleted`() =
        runBlocking {
            val cityId = insertTestCity()
            val alertId =
                database.alertDao().insertAlert(
                    Alert(
                        cityId = cityId,
                        alertCategory = WeatherAlertCategory.RAIN_FALL,
                        threshold = 10.0f,
                    ),
                )

            database.alertDao().deleteAlertById(alertId)

            // Previously the DAO was declared non-null, so Room threw here and the details screen
            // crashed when opened from a stale notification.
            assertThat(database.alertDao().getAlertWithCity(alertId)).isNull()
        }

    private suspend fun insertTestCity(): Long {
        val city =
            City(
                city = "Testville",
                cityName = "Testville",
                lat = 45.0,
                lng = -75.0,
                country = "Canada",
                iso2 = "CA",
                iso3 = "CAN",
                provStateName = "Ontario",
                capital = null,
                population = 100_000,
                id = 9_000_001,
            )
        database.cityDao().insertCity(city)
        return city.id
    }
}
