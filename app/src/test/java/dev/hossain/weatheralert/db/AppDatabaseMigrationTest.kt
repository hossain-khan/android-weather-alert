package dev.hossain.weatheralert.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.di.buildAppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Verifies the real [AppDatabase] migration chain against databases created from the
 * exported Room schemas.
 *
 * This intentionally opens the production database builder ([buildAppDatabase]) so a missing
 * or broken migration fails here instead of silently falling back to a destructive migration.
 */
@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val createdDatabases = mutableListOf<String>()

    @After
    fun tearDown() {
        createdDatabases.forEach { context.deleteDatabase(it) }
        createdDatabases.clear()
    }

    @Test
    fun `fresh database is seeded from the bundled city catalogue`() {
        val databaseName = newDatabaseName("fresh")
        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val cities = database.cityDao().getPopularCities(limit = 1).first()
                assertThat(cities).isNotEmpty()
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun `version 1 database migrates to latest and preserves alerts`() {
        val databaseName = newDatabaseName("v1")
        createDatabaseAtVersion(databaseName, version = 1)
        seedAlert(databaseName)

        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val alerts = database.alertDao().getAll()
                assertThat(alerts).hasSize(1)
                assertThat(alerts.single().notes).isEqualTo("migration test")
                assertThat(database.cityDao().getCityById(CITY_ID)).isNotNull()
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun `version 2 database migrates to latest using the 2 to 3 path`() {
        val databaseName = newDatabaseName("v2")
        createDatabaseAtVersion(databaseName, version = 2)
        seedAlert(databaseName)

        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val alerts = database.alertDao().getAll()
                assertThat(alerts).hasSize(1)
                assertThat(alerts.single().notes).isEqualTo("migration test")
                assertThat(database.cityDao().getCityById(CITY_ID)).isNotNull()
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun `version 5 database migrates, maps forecasts to alerts and drops orphan forecasts`() {
        val databaseName = newDatabaseName("v5")
        createDatabaseAtVersion(databaseName, version = 5)
        seedAlert(databaseName)
        insertForecast(databaseName, forecastId = 10, cityId = CITY_ID)
        // A second city with a cached forecast but no alert: the migration must drop it.
        insertCity(databaseName, cityId = ORPHAN_CITY_ID, name = "Orphan City")
        insertForecast(databaseName, forecastId = 11, cityId = ORPHAN_CITY_ID)

        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val alerts = database.alertDao().getAll()
                assertThat(alerts).hasSize(1)
                assertThat(alerts.single().notes).isEqualTo("migration test")
                assertThat(database.cityDao().getCityById(CITY_ID)).isNotNull()

                val forecasts = database.forecastDao().getCityForecastsByCityId(CITY_ID)
                assertThat(forecasts).hasSize(1)
                assertThat(forecasts.single().alertId).isEqualTo(ALERT_ID)
                assertThat(forecasts.single().cityId).isEqualTo(CITY_ID)
                assertThat(forecasts.single().hourlyPrecipitation).isEmpty()

                assertThat(database.forecastDao().getCityForecastsByCityId(ORPHAN_CITY_ID)).isEmpty()
            }
        } finally {
            database.close()
        }

        assertNoForeignKeyViolations(databaseName)
    }

    @Test
    fun `version 8 history survives deleting its alert with a null foreign key`() {
        val databaseName = newDatabaseName("v8")
        createDatabaseAtVersion(databaseName, version = 8)
        seedAlert(databaseName)
        insertAlertHistory(databaseName, historyId = 20, alertId = ALERT_ID)

        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val historyBefore = database.alertHistoryDao().getAll()
                assertThat(historyBefore).hasSize(1)
                assertThat(historyBefore.single().alertId).isEqualTo(ALERT_ID)
                assertThat(historyBefore.single().cityName).isEqualTo("Toronto")

                database.alertDao().deleteAlertById(ALERT_ID)

                assertThat(database.alertDao().getAll()).isEmpty()
                val historyAfter = database.alertHistoryDao().getAll()
                assertThat(historyAfter).hasSize(1)
                assertThat(historyAfter.single().alertId).isNull()
                assertThat(historyAfter.single().cityName).isEqualTo("Toronto")
            }
        } finally {
            database.close()
        }

        assertNoForeignKeyViolations(databaseName)
    }

    @Test
    fun `version 9 history migrates with is_test defaulting to false`() {
        val databaseName = newDatabaseName("v9")
        createDatabaseAtVersion(databaseName, version = 9)
        seedAlert(databaseName)
        insertAlertHistory(databaseName, historyId = 21, alertId = ALERT_ID)

        val database = buildAppDatabase(context, databaseName)
        try {
            runBlocking {
                val history = database.alertHistoryDao().getAll()
                assertThat(history).hasSize(1)
                assertThat(history.single().alertId).isEqualTo(ALERT_ID)
                assertThat(history.single().cityName).isEqualTo("Toronto")
                assertThat(history.single().isTest).isFalse()
            }
        } finally {
            database.close()
        }

        assertNoForeignKeyViolations(databaseName)
    }

    private fun createDatabaseAtVersion(
        databaseName: String,
        version: Int,
    ) {
        val databaseFile = context.getDatabasePath(databaseName)
        databaseFile.parentFile?.mkdirs()
        check(!databaseFile.exists()) { "Test database already exists: $databaseFile" }

        val schema = loadSchema(version).getJSONObject("database")
        val database = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)

        val entities = schema.getJSONArray("entities")
        for (entityIndex in 0 until entities.length()) {
            val entity = entities.getJSONObject(entityIndex)
            val tableName = entity.getString("tableName")
            database.execSQL(entity.getString("createSql").replace(TABLE_NAME_PLACEHOLDER, tableName))

            val indices = entity.optJSONArray("indices")
            if (indices != null) {
                for (index in 0 until indices.length()) {
                    val createSql = indices.getJSONObject(index).getString("createSql")
                    database.execSQL(createSql.replace(TABLE_NAME_PLACEHOLDER, tableName))
                }
            }
        }

        val setupQueries = schema.getJSONArray("setupQueries")
        for (queryIndex in 0 until setupQueries.length()) {
            database.execSQL(setupQueries.getString(queryIndex))
        }

        database.version = version
        database.close()
    }

    private fun seedAlert(databaseName: String) {
        withWritableDatabase(databaseName) { database ->
            database.execSQL(
                """
                INSERT INTO `cities`
                (`city`, `city_ascii`, `lat`, `lng`, `country`, `iso2`, `iso3`,
                 `admin_name`, `capital`, `population`, `id`)
                VALUES
                ('Toronto', 'Toronto', 43.6532, -79.3832, 'Canada', 'CA', 'CAN',
                 'Ontario', NULL, 2794356, $CITY_ID)
                """.trimIndent(),
            )
            database.execSQL(
                """
                INSERT INTO `alerts`
                (`id`, `city_id`, `alert_category`, `threshold`, `notes`)
                VALUES
                ($ALERT_ID, $CITY_ID, 'SNOW_FALL', 5.0, 'migration test')
                """.trimIndent(),
            )
        }
    }

    private fun insertCity(
        databaseName: String,
        cityId: Long,
        name: String,
    ) {
        withWritableDatabase(databaseName) { database ->
            database.execSQL(
                """
                INSERT INTO `cities`
                (`city`, `city_ascii`, `lat`, `lng`, `country`, `iso2`, `iso3`,
                 `admin_name`, `capital`, `population`, `id`)
                VALUES
                ('$name', '$name', 0.0, 0.0, 'Canada', 'CA', 'CAN',
                 NULL, NULL, NULL, $cityId)
                """.trimIndent(),
            )
        }
    }

    private fun insertAlertHistory(
        databaseName: String,
        historyId: Long,
        alertId: Long,
    ) {
        withWritableDatabase(databaseName) { database ->
            database.execSQL(
                """
                INSERT INTO `alert_history`
                (`id`, `alert_id`, `triggered_at`, `weather_value`, `threshold_value`,
                 `city_name`, `alert_category`)
                VALUES
                ($historyId, $alertId, 1700000000000, 12.0, 5.0, 'Toronto', 'SNOW_FALL')
                """.trimIndent(),
            )
        }
    }

    private fun insertForecast(
        databaseName: String,
        forecastId: Long,
        cityId: Long,
    ) {
        withWritableDatabase(databaseName) { database ->
            database.execSQL(
                """
                INSERT INTO `city_forecasts`
                (`forecast_id`, `cityId`, `latitude`, `longitude`,
                 `dailyCumulativeSnow`, `nextDaySnow`, `dailyCumulativeRain`, `nextDayRain`,
                 `forecastSourceService`, `created_at`, `hourlyPrecipitation`)
                VALUES
                ($forecastId, $cityId, 43.6532, -79.3832,
                 10.0, 0.0, 0.0, 0.0,
                 'OPEN_WEATHER_MAP', 1700000000000, '[]')
                """.trimIndent(),
            )
        }
    }

    private fun assertNoForeignKeyViolations(databaseName: String) {
        withWritableDatabase(databaseName) { database ->
            database.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                assertThat(cursor.count).isEqualTo(0)
            }
        }
    }

    private fun withWritableDatabase(
        databaseName: String,
        block: (SQLiteDatabase) -> Unit,
    ) {
        val database =
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(databaseName).path,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    private fun loadSchema(version: Int): JSONObject {
        val resourcePath = "${AppDatabase::class.java.name}/$version.json"
        val stream =
            javaClass.classLoader?.getResourceAsStream(resourcePath)
                ?: error(
                    "Schema $version was not found on the test classpath ($resourcePath). " +
                        "Ensure app/src/test resources include app/schemas.",
                )
        return stream.bufferedReader().use { JSONObject(it.readText()) }
    }

    private fun newDatabaseName(suffix: String): String {
        val name = "migration-test-$suffix-${System.nanoTime()}.db"
        createdDatabases += name
        return name
    }

    private companion object {
        const val TABLE_NAME_PLACEHOLDER = "\${TABLE_NAME}"
        const val CITY_ID = 1L
        const val ORPHAN_CITY_ID = 2L
        const val ALERT_ID = 1L
    }
}
