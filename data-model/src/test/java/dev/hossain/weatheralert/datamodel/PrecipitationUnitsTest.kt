package dev.hossain.weatheralert.datamodel

import org.junit.Assert.assertEquals
import org.junit.Test

class PrecipitationUnitsTest {
    @Test
    fun `converts centimetres to millimetres`() {
        assertEquals(10.0, 1.0.centimetersToMillimeters(), 0.0)
        assertEquals(42.5, 4.25.centimetersToMillimeters(), 0.0)
    }

    @Test
    fun `sums only the next device-local calendar day`() {
        val hourly =
            listOf(
                HourlyPrecipitation(isoDateTime = "2025-01-11T23:00:00-05:00", snow = 1.0),
                HourlyPrecipitation(isoDateTime = "2025-01-12T00:00:00-05:00", snow = 2.0),
                HourlyPrecipitation(isoDateTime = "2025-01-12T23:00:00-05:00", snow = 3.0),
                HourlyPrecipitation(isoDateTime = "2025-01-13T00:00:00-05:00", snow = 4.0),
            )

        assertEquals(5.0, hourly.sumOnNextLocalDay { it.snow }, 0.0)
    }

    @Test
    fun `returns zero when there is no next day`() {
        val hourly =
            listOf(
                HourlyPrecipitation(isoDateTime = "2025-01-12T00:00:00-05:00", rain = 2.0),
            )

        assertEquals(0.0, hourly.sumOnNextLocalDay { it.rain }, 0.0)
        assertEquals(0.0, emptyList<HourlyPrecipitation>().sumOnNextLocalDay { it.rain }, 0.0)
    }
}
