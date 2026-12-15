package dev.hossain.weatheralert.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.work.DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * Tests for [PreferencesManager] error handling when DataStore emits [IOException],
 * contains unknown/corrupt enum values, or stores unsupported update intervals.
 *
 * Storage is a real file-backed [DataStore] created per test, so tests never mutate the
 * process-wide preference file used by other tests.
 */
class PreferencesManagerErrorHandlingTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesManager: PreferencesManager

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore =
            PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { File(temporaryFolder.root, "user_preferences.preferences_pb") },
            )
        preferencesManager = PreferencesManager(dataStore)
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    @Test
    fun preferredWeatherForecastService_unknownEnumValueFallsBackToDefault() =
        runTest {
            dataStore.edit { preferences ->
                preferences[UserPreferences.preferredWeatherServiceKey] = "UNKNOWN_REMOVED_PROVIDER"
            }

            assertThat(preferencesManager.preferredWeatherForecastService.first())
                .isEqualTo(WeatherForecastService.WEATHER_API)
            assertThat(preferencesManager.preferredWeatherForecastServiceSync)
                .isEqualTo(WeatherForecastService.WEATHER_API)
        }

    @Test
    fun preferredUpdateInterval_unsupportedStoredValueFallsBackToDefault() =
        runTest {
            dataStore.edit { preferences ->
                preferences[UserPreferences.preferredUpdateIntervalKey] = 99L
            }

            assertThat(preferencesManager.preferredUpdateInterval.first())
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(preferencesManager.preferredUpdateIntervalSync)
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
        }

    @Test
    fun savePreferredUpdateInterval_unsupportedValueNormalizesToDefault() =
        runTest {
            preferencesManager.savePreferredUpdateInterval(0L)

            val rawStoredInterval = dataStore.data.first()[UserPreferences.preferredUpdateIntervalKey]
            assertThat(rawStoredInterval).isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(preferencesManager.preferredUpdateInterval.first())
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(preferencesManager.preferredUpdateIntervalSync)
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
        }

    @Test
    fun savePreferredUpdateInterval_supportedValueIsPreserved() =
        runTest {
            listOf(6L, 18L).forEach { interval ->
                preferencesManager.savePreferredUpdateInterval(interval)

                val rawStoredInterval = dataStore.data.first()[UserPreferences.preferredUpdateIntervalKey]
                assertThat(rawStoredInterval).isEqualTo(interval)
                assertThat(preferencesManager.preferredUpdateInterval.first()).isEqualTo(interval)
            }
        }

    @Test
    fun transientIOException_doesNotEmitFallbackDefaults() =
        runTest {
            val flakyDataStore =
                FlakyDataStore(failures = 2) {
                    preferencesOf(UserPreferences.lastWeatherCheckTimeKey to 123_456L)
                }

            val manager = PreferencesManager(flakyDataStore, maxRetries = 3, baseRetryDelayMillis = 0L)

            // A retry window must not leak "no preferences" to collectors: the old implementation
            // emitted 0L here, which reset onboarding/provider/interval state on a transient hiccup.
            assertThat(manager.lastWeatherCheckTime.first()).isEqualTo(123_456L)
            assertThat(flakyDataStore.readAttempts).isEqualTo(3)
        }

    @Test
    fun transientIOException_keepsBlockingReadersOnStoredValue() =
        runTest {
            val flakyDataStore =
                FlakyDataStore(failures = 1) {
                    preferencesOf(UserPreferences.preferredUpdateIntervalKey to 6L)
                }

            val manager = PreferencesManager(flakyDataStore, maxRetries = 3, baseRetryDelayMillis = 0L)

            // Previously the fallback emission won `first()` and the reader reported the default 12h.
            assertThat(manager.preferredUpdateIntervalSync).isEqualTo(6L)
            assertThat(flakyDataStore.readAttempts).isEqualTo(2)
        }

    @Test
    fun persistentIOException_servesDefaultsOnceThenRecovers() =
        runTest {
            val flakyDataStore =
                FlakyDataStore(failures = 4) {
                    preferencesOf(UserPreferences.lastWeatherCheckTimeKey to 999_999L)
                }

            val manager =
                PreferencesManager(
                    dataStore = flakyDataStore,
                    maxRetries = 3,
                    baseRetryDelayMillis = 0L,
                    giveUpRetryDelayMillis = 1_000L,
                )

            val emissions = manager.lastWeatherCheckTime.take(2).toList()

            // Exactly one fallback emission (not one per attempt), then recovery because the
            // stream is re-subscribed instead of completing permanently.
            assertThat(emissions).containsExactly(0L, 999_999L).inOrder()
            assertThat(flakyDataStore.readAttempts).isEqualTo(5)
        }

    @Test
    fun allPreferenceReadersFallBackToDefaultsWhenStorageKeepsFailing() =
        runTest {
            val manager =
                PreferencesManager(
                    dataStore = FlakyDataStore(failures = Int.MAX_VALUE) { emptyPreferences() },
                    maxRetries = 0,
                    giveUpRetryDelayMillis = 0L,
                )

            assertThat(manager.preferredWeatherForecastService.first())
                .isEqualTo(WeatherForecastService.WEATHER_API)
            assertThat(manager.preferredWeatherForecastServiceSync)
                .isEqualTo(WeatherForecastService.WEATHER_API)

            assertThat(manager.preferredUpdateInterval.first())
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(manager.preferredUpdateIntervalSync)
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)

            assertThat(manager.isOnboardingCompleted.first()).isFalse()
            assertThat(manager.isOnboardingCompletedSync).isFalse()

            assertThat(manager.lastWeatherCheckTime.first()).isEqualTo(0L)

            assertThat(manager.userApiKey(WeatherForecastService.OPEN_WEATHER_MAP).first()).isNull()
            assertThat(manager.savedApiKey(WeatherForecastService.OPEN_WEATHER_MAP)).isNull()
        }

    @Test
    fun nonIOException_isNotSwallowed() =
        runTest {
            val crashingDataStore =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> =
                        flow {
                            throw IllegalStateException("Unexpected failure")
                        }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
                }
            val manager = PreferencesManager(crashingDataStore, maxRetries = 3)

            val failure = runCatching { manager.lastWeatherCheckTime.first() }.exceptionOrNull()

            assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        }

    @Test
    fun corruptPreferencesFile_isReplacedWithDefaults() =
        runTest {
            val corruptFile = File(temporaryFolder.root, "corrupt.preferences_pb")
            corruptFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))

            val corruptDataStore =
                PreferenceDataStoreFactory.create(
                    corruptionHandler = preferencesCorruptionHandler,
                    scope = dataStoreScope,
                    produceFile = { corruptFile },
                )

            assertThat(corruptDataStore.data.first().asMap()).isEmpty()

            // The handler recovers the store, so the app keeps reading/writing instead of
            // treating the corruption as an endless transient read failure.
            corruptDataStore.edit { preferences ->
                preferences[UserPreferences.preferredUpdateIntervalKey] = 6L
            }
            assertThat(PreferencesManager(corruptDataStore).preferredUpdateInterval.first()).isEqualTo(6L)
        }

    /**
     * DataStore whose reads fail [failures] times before emitting [successfulReading].
     */
    private class FlakyDataStore(
        private val failures: Int,
        private val successfulReading: () -> Preferences,
    ) : DataStore<Preferences> {
        var readAttempts: Int = 0
            private set

        override val data: Flow<Preferences> =
            flow {
                readAttempts++
                if (readAttempts <= failures) {
                    throw IOException("Simulated disk read failure #$readAttempts")
                }
                emit(successfulReading())
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
    }
}
