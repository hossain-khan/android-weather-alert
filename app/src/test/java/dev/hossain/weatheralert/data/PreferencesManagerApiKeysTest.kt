package dev.hossain.weatheralert.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferencesManagerApiKeysTest {
    private val preferences = PreferencesManager(ApplicationProvider.getApplicationContext<Context>())
    private val keyedProviders =
        listOf(
            WeatherForecastService.OPEN_WEATHER_MAP,
            WeatherForecastService.TOMORROW_IO,
            WeatherForecastService.WEATHER_API,
            WeatherForecastService.VISUAL_CROSSING,
        )

    @Test
    fun `removing a provider key preserves the other provider keys`() =
        runTest {
            saveProviderKeys()

            for (provider in keyedProviders) {
                preferences.removeApiKey(provider)
                for (other in keyedProviders) {
                    val expected = if (other == provider) null else keyFor(other)
                    assertThat(preferences.userApiKey(other).first()).isEqualTo(expected)
                }
                preferences.saveUserApiKey(provider, keyFor(provider))
            }
        }

    @Test
    fun `clearing provider keys keeps the preferred forecast service`() =
        runTest {
            val selected = WeatherForecastService.VISUAL_CROSSING
            preferences.savePreferredWeatherService(selected)
            saveProviderKeys()

            preferences.clearUserApiKeys()

            for (provider in keyedProviders) {
                assertThat(preferences.userApiKey(provider).first()).isNull()
            }
            assertThat(preferences.preferredWeatherForecastService.first()).isEqualTo(selected)
        }

    @Test
    fun `Open-Meteo does not accept saved API keys`() =
        runTest {
            val provider = WeatherForecastService.OPEN_METEO

            assertThat(runCatching { preferences.userApiKey(provider).first() }.exceptionOrNull())
                .isInstanceOf(IllegalStateException::class.java)
            assertThat(runCatching { preferences.saveUserApiKey(provider, "unused") }.exceptionOrNull())
                .isInstanceOf(IllegalStateException::class.java)
            assertThat(runCatching { preferences.removeApiKey(provider) }.exceptionOrNull())
                .isInstanceOf(IllegalStateException::class.java)
        }

    private suspend fun saveProviderKeys() {
        for (provider in keyedProviders) {
            preferences.saveUserApiKey(provider, keyFor(provider))
        }
    }

    private fun keyFor(provider: WeatherForecastService): String = "test-key-for-${provider.name}"
}
