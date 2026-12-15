package dev.hossain.weatheralert.ui.addalert

import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherForecastService
import org.junit.Test

/**
 * The "Add Key" snackbar must appear for every provider whose failure is caused by an
 * exhausted/invalid key, including WeatherAPI's 403, so the bundled-key failure is recoverable.
 */
class ApiKeyRecoveryMappingTest {
    @Test
    fun `weather api quota failure is recoverable with a user key`() {
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 403),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 500),
        ).isFalse()
    }

    @Test
    fun `open weather map maps unauthorized and rate limit to the key flow`() {
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.OPEN_WEATHER_MAP, code = 401),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.OPEN_WEATHER_MAP, code = 429),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.OPEN_WEATHER_MAP, code = 404),
        ).isFalse()
    }

    @Test
    fun `tomorrow io forbidden is recoverable`() {
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.TOMORROW_IO, code = 403),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.TOMORROW_IO, code = 401),
        ).isFalse()
    }

    @Test
    fun `open meteo and unknown services never route to the key flow`() {
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.OPEN_METEO, code = 403),
        ).isFalse()
        assertThat(isApiKeyRecoverableHttpFailure(service = null, code = 403)).isFalse()
    }
}
