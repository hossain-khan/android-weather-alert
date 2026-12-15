package dev.hossain.weatheralert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import dev.hossain.weatheralert.work.DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/**
 * Tests for [PreferencesManager] error handling when DataStore emits [IOException],
 * contains unknown/corrupt enum values, or stores unsupported update intervals.
 */
@RunWith(RobolectricTestRunner::class)
class PreferencesManagerErrorHandlingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferencesManager = PreferencesManager(context)

    @Before
    fun setUp() =
        runTest {
            context.dataStore.edit { preferences ->
                preferences.clear()
            }
        }

    @Test
    fun preferredWeatherForecastService_unknownEnumValueFallsBackToDefault() =
        runTest {
            context.dataStore.edit { preferences ->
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
            context.dataStore.edit { preferences ->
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

            val rawStoredInterval = context.dataStore.data.first()[UserPreferences.preferredUpdateIntervalKey]
            assertThat(rawStoredInterval).isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(preferencesManager.preferredUpdateInterval.first())
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
            assertThat(preferencesManager.preferredUpdateIntervalSync)
                .isEqualTo(DEFAULT_WEATHER_UPDATE_INTERVAL_HOURS)
        }

    @Test
    fun dataStoreIOException_fallsBackSafelyAcrossAllPreferenceReaders() =
        runTest {
            val failingDataStore =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> =
                        flow {
                            throw IOException("Simulated disk read failure")
                        }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
                }
            val manager = PreferencesManager(failingDataStore)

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
    fun dataStoreIOException_retriesAndRecoversForLongLivedCollector() =
        runTest {
            var attempts = 0
            val recoveringDataStore =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> =
                        flow {
                            attempts++
                            if (attempts == 1) {
                                throw IOException("Transient read failure")
                            }
                            emit(preferencesOf(UserPreferences.lastWeatherCheckTimeKey to 123_456L))
                        }

                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = emptyPreferences()
                }
            val manager = PreferencesManager(recoveringDataStore)

            val emissions = manager.lastWeatherCheckTime.take(2).toList()

            assertThat(emissions).containsExactly(0L, 123_456L).inOrder()
            assertThat(attempts).isEqualTo(2)
        }
}
