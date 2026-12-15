package dev.hossain.weatheralert.datamodel

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

class PrecipitationUnitsTest {
    private val originalTimeZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `converts centimetres to millimetres`() {
        assertEquals(10.0, 1.0.centimetersToMillimeters(), 0.0)
        assertEquals(42.5, 4.25.centimetersToMillimeters(), 0.0)
    }

    @Test
    fun `sums only tomorrow in the device-local calendar`() {
        val hourly =
            listOf(
                HourlyPrecipitation(isoDateTime = "2025-01-11T23:00:00-05:00", snow = 1.0),
                HourlyPrecipitation(isoDateTime = "2025-01-12T00:00:00-05:00", snow = 2.0),
                HourlyPrecipitation(isoDateTime = "2025-01-12T23:00:00-05:00", snow = 3.0),
                HourlyPrecipitation(isoDateTime = "2025-01-13T00:00:00-05:00", snow = 4.0),
            )
        // Jan 11, 12:00 in Toronto
        val currentTimeMillis = Instant.parse("2025-01-11T17:00:00Z").toEpochMilli()

        assertEquals(5.0, hourly.sumOnNextLocalDay(currentTimeMillis) { it.snow }, 0.0)
    }

    @Test
    fun `forecast beginning after midnight still uses the actual tomorrow`() {
        // Current time is Jan 11; the first available hour is already Jan 12.
        val hourly =
            listOf(
                HourlyPrecipitation(isoDateTime = "2025-01-12T01:00:00-05:00", snow = 2.0),
                HourlyPrecipitation(isoDateTime = "2025-01-13T01:00:00-05:00", snow = 4.0),
            )
        val currentTimeMillis = Instant.parse("2025-01-11T17:00:00Z").toEpochMilli()

        assertEquals(2.0, hourly.sumOnNextLocalDay(currentTimeMillis) { it.snow }, 0.0)
    }

    @Test
    fun `returns zero when tomorrow is absent`() {
        val hourly =
            listOf(
                HourlyPrecipitation(isoDateTime = "2025-01-12T00:00:00-05:00", rain = 2.0),
            )
        val currentTimeMillis = Instant.parse("2025-01-12T17:00:00Z").toEpochMilli()

        assertEquals(0.0, hourly.sumOnNextLocalDay(currentTimeMillis) { it.rain }, 0.0)
        assertEquals(0.0, emptyList<HourlyPrecipitation>().sumOnNextLocalDay(currentTimeMillis) { it.rain }, 0.0)
    }
}
