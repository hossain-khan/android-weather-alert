package dev.hossain.weatheralert.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Uses a fixed clock so the 24-hour boundary is deterministic.
 *
 * These tests used to compare against a live `System.currentTimeMillis()`, so a millisecond
 * elapsing between the test's read and the implementation's read flipped
 * `isOlderThan24Hours(exactly 24 hours ago)` from false to true and failed the build at random.
 */
class TimeUtilTest {
    private val fixedClock =
        Clock.fixed(Instant.parse("2025-01-05T00:00:00Z"), ZoneId.systemDefault())

    private val timeUtil: TimeUtil =
        TimeUtilImpl(
            object : ClockProvider {
                override fun getClock(): Clock = fixedClock
            },
        )

    private val now = fixedClock.millis()

    @Test
    fun getCurrentTimeMillis_returnsTheProviderClockTime() {
        assertThat(timeUtil.getCurrentTimeMillis()).isEqualTo(now)
    }

    @Test
    fun isOlderThan24Hours_returnsFalseForCurrentTimestamp() {
        assertThat(timeUtil.isOlderThan24Hours(timeInMillis = now)).isFalse()
    }

    @Test
    fun isOlderThan24Hours_returnsFalseForTimestamp1HourAgo() {
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.HOURS.toMillis(1)),
        ).isFalse()
    }

    @Test
    fun isOlderThan24Hours_returnsFalseForTimestamp23HoursAgo() {
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.HOURS.toMillis(23)),
        ).isFalse()
    }

    @Test
    fun isOlderThan24Hours_returnsFalseForTimestampExactly24HoursAgo() {
        // The implementation uses > (greater than), so exactly 24 hours is still fresh.
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.DAYS.toMillis(1)),
        ).isFalse()
    }

    @Test
    fun isOlderThan24Hours_returnsTrueForTimestampJustOver24HoursAgo() {
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.DAYS.toMillis(1) - 1),
        ).isTrue()
    }

    @Test
    fun isOlderThan24Hours_returnsTrueForTimestamp48HoursAgo() {
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.DAYS.toMillis(2)),
        ).isTrue()
    }

    @Test
    fun isOlderThan24Hours_returnsTrueForVeryOldTimestamp() {
        assertThat(
            timeUtil.isOlderThan24Hours(timeInMillis = now - TimeUnit.DAYS.toMillis(7)),
        ).isTrue()
    }
}
