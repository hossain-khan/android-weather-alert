package dev.hossain.weatheralert.ui.alertslist

import com.google.common.truth.Truth.assertThat
import dev.hossain.weatheralert.data.AlertTileData
import dev.hossain.weatheralert.datamodel.WeatherAlertCategory
import org.junit.Test

/**
 * [restoredAt] is used when a failed delete puts a tile back and when the user taps undo. Both use
 * an index captured earlier, so it can be out of bounds by then (issue #596 crashed here).
 */
class AlertTileRestoreTest {
    @Test
    fun `restoring into an empty list clamps to the first position`() {
        val restored = emptyList<AlertTileData>().restoredAt(index = 5, item = tile(1))

        assertThat(restored.map { it.alertId }).containsExactly(1L)
    }

    @Test
    fun `restoring past the end appends instead of throwing`() {
        val existing = listOf(tile(1), tile(2))

        val restored = existing.restoredAt(index = 7, item = tile(3))

        assertThat(restored.map { it.alertId }).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test
    fun `negative index clamps to the first position`() {
        val existing = listOf(tile(1))

        val restored = existing.restoredAt(index = -3, item = tile(2))

        assertThat(restored.map { it.alertId }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `in-range index restores at the original position`() {
        val existing = listOf(tile(1), tile(3))

        val restored = existing.restoredAt(index = 1, item = tile(2))

        assertThat(restored.map { it.alertId }).containsExactly(1L, 2L, 3L).inOrder()
    }

    private fun tile(id: Long): AlertTileData =
        AlertTileData(
            alertId = id,
            cityInfo = "City $id",
            lat = 0.0,
            lon = 0.0,
            category = WeatherAlertCategory.SNOW_FALL,
            threshold = "5 mm",
            currentStatus = "0 mm",
            isAlertActive = false,
            alertNote = "",
            forecastSourceName = "OpenWeatherMap",
        )
}
