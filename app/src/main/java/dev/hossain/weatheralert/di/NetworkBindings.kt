package dev.hossain.weatheralert.di

import android.content.Context
import dev.hossain.weatheralert.BuildConfig
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.io.File

/**
 * Network-related dependency bindings.
 * Service-specific bindings have been moved to their respective modules using @ContributesTo.
 */
@BindingContainer
object NetworkBindings {
    @Provides
    fun provideOkHttpClient(context: Context): OkHttpClient {
        val cacheSize = 10 * 1024 * 1024 // 10 MB
        val cacheDir = File(context.cacheDir, "http_cache")
        val cache = Cache(cacheDir, cacheSize.toLong())

        return OkHttpClient
            .Builder()
            .cache(cache)
            // Added to simulate and test with static forecast response
            // .addInterceptor(SimulatedResponseInterceptor(context))
            .addInterceptor(createHttpLoggingInterceptor(isDebugBuild = BuildConfig.DEBUG))
            .build()
    }
}

/**
 * Creates the OkHttp logger used by the shared client.
 *
 * Release builds must not use [HttpLoggingInterceptor.Level.BODY] or
 * [HttpLoggingInterceptor.Level.BASIC]. Provider credentials are query parameters
 * (`appid`, `apikey`, `key`), and BASIC still prints the full URL, so NONE is the only
 * safe release level. BODY remains enabled for debug builds.
 */
internal fun createHttpLoggingInterceptor(isDebugBuild: Boolean): HttpLoggingInterceptor =
    HttpLoggingInterceptor().apply {
        level =
            if (isDebugBuild) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        redactHeader("Authorization")
    }
