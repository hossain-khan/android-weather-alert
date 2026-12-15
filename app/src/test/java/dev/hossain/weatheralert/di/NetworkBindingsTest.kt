package dev.hossain.weatheralert.di

import com.google.common.truth.Truth.assertThat
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Test

/**
 * Verifies that HTTP body logging is limited to debug builds.
 *
 * Release builds must stay at [HttpLoggingInterceptor.Level.NONE] because provider
 * credentials are query parameters (`appid`, `apikey`, `key`); BASIC would still log
 * the full URL and leak them.
 */
class NetworkBindingsTest {
    @Test
    fun `debug build logs full request and response bodies`() {
        val interceptor = createHttpLoggingInterceptor(isDebugBuild = true)

        assertThat(interceptor.level).isEqualTo(HttpLoggingInterceptor.Level.BODY)
    }

    @Test
    fun `release build disables http logging`() {
        val interceptor = createHttpLoggingInterceptor(isDebugBuild = false)

        assertThat(interceptor.level).isEqualTo(HttpLoggingInterceptor.Level.NONE)
    }
}
