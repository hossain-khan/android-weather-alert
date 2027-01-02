package dev.hossain.weatheralert.ui.theme

import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Verifies [WindowSizeClass.dimensions] maps width breakpoints to the expected spacing values.
 */
class DimensionsTest {
    @Test
    fun `compact width uses compact dimensions`() {
        val dimensions = WindowSizeClass(widthDp = 412f, heightDp = 915f).dimensions()

        assertThat(dimensions.smallPadding).isEqualTo(8.dp)
        assertThat(dimensions.mediumPadding).isEqualTo(16.dp)
        assertThat(dimensions.largePadding).isEqualTo(24.dp)
        assertThat(dimensions.horizontalScreenPadding).isEqualTo(16.dp)
        assertThat(dimensions.verticalScreenPadding).isEqualTo(16.dp)
    }

    @Test
    fun `medium width breakpoint uses medium dimensions`() {
        val dimensions = WindowSizeClass(widthDp = 600f, heightDp = 900f).dimensions()

        assertThat(dimensions.smallPadding).isEqualTo(16.dp)
        assertThat(dimensions.mediumPadding).isEqualTo(24.dp)
        assertThat(dimensions.largePadding).isEqualTo(32.dp)
        assertThat(dimensions.horizontalScreenPadding).isEqualTo(48.dp)
        assertThat(dimensions.verticalScreenPadding).isEqualTo(24.dp)
    }

    @Test
    fun `expanded width breakpoint uses expanded dimensions`() {
        val dimensions = WindowSizeClass(widthDp = 840f, heightDp = 900f).dimensions()

        assertThat(dimensions.smallPadding).isEqualTo(24.dp)
        assertThat(dimensions.mediumPadding).isEqualTo(32.dp)
        assertThat(dimensions.largePadding).isEqualTo(40.dp)
        assertThat(dimensions.horizontalScreenPadding).isEqualTo(64.dp)
        assertThat(dimensions.verticalScreenPadding).isEqualTo(24.dp)
    }

    @Test
    fun `large width above expanded breakpoint keeps expanded dimensions`() {
        val dimensions = WindowSizeClass(widthDp = 1280f, heightDp = 800f).dimensions()

        assertThat(dimensions.horizontalScreenPadding).isEqualTo(64.dp)
    }
}
