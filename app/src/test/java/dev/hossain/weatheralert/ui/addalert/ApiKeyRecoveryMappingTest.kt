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
    fun `weather api invalid key and quota failures are recoverable with a user key`() {
        // 401 = invalid key, 403 = disabled or quota exhausted.
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 401),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 403),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 500),
        ).isFalse()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.WEATHER_API, code = 404),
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
    fun `visual crossing unauthorized and rate limit failures are recoverable`() {
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.VISUAL_CROSSING, code = 401),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.VISUAL_CROSSING, code = 429),
        ).isTrue()
        assertThat(
            isApiKeyRecoverableHttpFailure(WeatherForecastService.VISUAL_CROSSING, code = 404),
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
