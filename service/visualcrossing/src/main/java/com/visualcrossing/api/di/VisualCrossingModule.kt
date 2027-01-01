package com.visualcrossing.api.di

import com.slack.eithernet.integration.retrofit.ApiResultCallAdapterFactory
import com.slack.eithernet.integration.retrofit.ApiResultConverterFactory
import com.visualcrossing.api.VisualCrossingService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * Metro DI module for Visual Crossing Timeline Weather API service.
 * Uses @ContributesTo to automatically contribute bindings to the app graph.
 */
@ContributesTo(AppScope::class)
interface VisualCrossingModule {
    companion object {
        private const val NAMED_SERVICE_VISUAL_CROSSING = "VisualCrossing"

        // Unit test backdoor to allow setting base URL using mock server.
        // By default, it's set to the weather service base URL.
        // Made public for test access from app module.
        var visualCrossingBaseUrl: HttpUrl = "https://weather.visualcrossing.com/".toHttpUrl()

        @Provides
        @SingleIn(AppScope::class)
        @Named(NAMED_SERVICE_VISUAL_CROSSING)
        fun provideVisualCrossingRetrofit(okHttpClient: OkHttpClient): Retrofit =
            Retrofit
                .Builder()
                .baseUrl(visualCrossingBaseUrl)
                .addConverterFactory(ApiResultConverterFactory)
                .addCallAdapterFactory(ApiResultCallAdapterFactory)
                .addConverterFactory(MoshiConverterFactory.create())
                .client(okHttpClient)
                .build()

        @Provides
        @SingleIn(AppScope::class)
        fun provideVisualCrossingService(
            @Named(NAMED_SERVICE_VISUAL_CROSSING) retrofit: Retrofit,
        ): VisualCrossingService =
            retrofit
                .create(VisualCrossingService::class.java)
    }
}
