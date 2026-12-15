package dev.hossain.weatheralert.ui.alertslist

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The single snackbar owner is keyed on [snackbarKey]. Changing a pending undo must not restart an
 * error that is already showing, otherwise its timeout keeps being postponed.
 */
class SnackbarKeyTest {
    @Test
    fun `an active error keeps the key stable while pending deletions change`() {
        val before = snackbarKey(userMessage = "Couldn't delete alert.", deletedAlertId = 1L)
        val after = snackbarKey(userMessage = "Couldn't delete alert.", deletedAlertId = 2L)

        assertThat(after).isEqualTo(before)
    }

    @Test
    fun `without an error the key tracks the pending deletion`() {
        assertThat(snackbarKey(userMessage = null, deletedAlertId = 2L))
            .isNotEqualTo(snackbarKey(userMessage = null, deletedAlertId = 1L))
    }

    @Test
    fun `with nothing pending the key is empty`() {
        assertThat(snackbarKey(userMessage = null, deletedAlertId = null)).isNull()
    }
}
