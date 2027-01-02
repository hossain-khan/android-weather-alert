package dev.hossain.weatheralert.ui.addalert

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThresholdFormattingTest {
    @Test
    fun `formats 20mm with cm and inch equivalents`() {
        assertThat(formatThresholdEquivalents(20.0f)).isEqualTo("≈ 2.0 cm  •  0.8 in")
    }

    @Test
    fun `formats 10mm with cm and inch equivalents`() {
        assertThat(formatThresholdEquivalents(10.0f)).isEqualTo("≈ 1.0 cm  •  0.4 in")
    }

    @Test
    fun `formats 25_4mm as 1 inch`() {
        assertThat(formatThresholdEquivalents(25.4f)).isEqualTo("≈ 2.5 cm  •  1.0 in")
    }
}
