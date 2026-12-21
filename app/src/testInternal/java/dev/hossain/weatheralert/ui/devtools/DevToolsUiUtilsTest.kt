package dev.hossain.weatheralert.ui.devtools

import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import org.junit.Test

class DevToolsUiUtilsTest {
    @Test
    fun `maskApiKey shows only last four characters for long keys`() {
        assertThat(maskApiKey("abc123def456ghi789")).isEqualTo("****i789")
        assertThat(maskApiKey("12345678")).isEqualTo("****5678")
    }

    @Test
    fun `maskApiKey masks short and blank keys`() {
        assertThat(maskApiKey("")).isEqualTo("Not set")
        assertThat(maskApiKey("   ")).isEqualTo("Not set")
        assertThat(maskApiKey("abc")).isEqualTo("****")
        assertThat(maskApiKey("abcdefg")).isEqualTo("****")
    }

    @Test
    fun `formatBytes formats binary units`() {
        assertThat(formatBytes(0)).isEqualTo("0 B")
        assertThat(formatBytes(512)).isEqualTo("512 B")
        assertThat(formatBytes(1536)).isEqualTo("1.5 KB")
        assertThat(formatBytes(2L * 1024 * 1024)).isEqualTo("2.0 MB")
        assertThat(formatBytes(3L * 1024 * 1024 * 1024)).isEqualTo("3.0 GB")
    }

    @Test
    fun `formatDate returns N_A for zero timestamp`() {
        assertThat(formatDate(0L)).isEqualTo("N/A")
        assertThat(formatDateShort(0L)).isEqualTo("N/A")
        assertThat(formatDate(1700000000000L)).isNotEmpty()
        assertThat(formatDateShort(1700000000000L)).isNotEmpty()
    }

    @Test
    fun `alertCategoryLabel returns readable labels`() {
        assertThat(alertCategoryLabel(WeatherAlertCategory.SNOW_FALL)).isEqualTo("Snow")
        assertThat(alertCategoryLabel(WeatherAlertCategory.RAIN_FALL)).isEqualTo("Rain")
    }
}
