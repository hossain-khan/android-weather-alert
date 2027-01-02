package dev.hossain.weatheralert.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackgroundCheckFailurePersistenceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createPreferencesManager(): PreferencesManager {
        val dataStore =
            PreferenceDataStoreFactory.create(
                produceFile = { tempFolder.newFile("test_prefs.preferences_pb") },
            )
        return PreferencesManager(dataStore)
    }

    @Test
    fun `saves reads and clears background check failure`() =
        runTest {
            val prefs = createPreferencesManager()
            assertThat(prefs.lastBackgroundCheckFailure.first()).isNull()

            val failure =
                BackgroundCheckFailure(
                    type = BackgroundCheckFailureType.AUTH_OR_QUOTA,
                    serviceName = "Visual Crossing",
                    timestampMillis = 123456L,
                    httpCode = 401,
                )
            prefs.saveLastBackgroundCheckFailure(failure)

            assertThat(prefs.lastBackgroundCheckFailure.first()).isEqualTo(failure)

            prefs.clearLastBackgroundCheckFailure()
            assertThat(prefs.lastBackgroundCheckFailure.first()).isNull()
        }

    @Test
    fun `toggles simulated disabled notifications flag`() =
        runTest {
            val prefs = createPreferencesManager()
            assertThat(prefs.isNotificationsDisabledSimulated.first()).isFalse()

            prefs.setSimulateNotificationsDisabled(true)
            assertThat(prefs.isNotificationsDisabledSimulated.first()).isTrue()

            prefs.setSimulateNotificationsDisabled(false)
            assertThat(prefs.isNotificationsDisabledSimulated.first()).isFalse()
        }

    @Test
    fun `saves and reads failure without http code`() =
        runTest {
            val prefs = createPreferencesManager()
            val failure =
                BackgroundCheckFailure(
                    type = BackgroundCheckFailureType.NETWORK_OR_UNKNOWN,
                    serviceName = "WeatherAPI",
                    timestampMillis = 999L,
                    httpCode = null,
                )
            prefs.saveLastBackgroundCheckFailure(failure)

            assertThat(prefs.lastBackgroundCheckFailure.first()).isEqualTo(failure)
        }
}
