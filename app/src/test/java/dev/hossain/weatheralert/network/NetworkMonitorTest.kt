package dev.hossain.weatheralert.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
class NetworkMonitorTest {
    @Test
    fun `connectivity follows all registered internet networks`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val connectivity = shadowOf(context.getSystemService(ConnectivityManager::class.java))
        val monitor = NetworkMonitor(context)
        val wifi = ShadowNetwork.newInstance(60)
        val cellular = ShadowNetwork.newInstance(61)
        val localOnly = ShadowNetworkCapabilities.newInstance()
        val internet = shadowOf(ShadowNetworkCapabilities.newInstance()).addCapability(NET_CAPABILITY_INTERNET)

        assertThat(monitor.isConnected.value).isFalse()
        monitor.startMonitoring()
        val callback = connectivity.networkCallbacks.single()

        connectivity.setNetworkCapabilities(wifi, localOnly)
        callback.onAvailable(wifi)
        assertThat(monitor.isConnected.value).isFalse()

        callback.onCapabilitiesChanged(wifi, internet)
        assertThat(monitor.isConnected.value).isTrue()

        connectivity.setNetworkCapabilities(cellular, internet)
        callback.onAvailable(cellular)
        callback.onCapabilitiesChanged(wifi, localOnly)
        assertThat(monitor.isConnected.value).isTrue()

        callback.onLost(cellular)
        assertThat(monitor.isConnected.value).isFalse()

        monitor.stopMonitoring()
        assertThat(connectivity.networkCallbacks).doesNotContain(callback)
    }
}
