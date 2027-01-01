package com.visualcrossing.api

import com.slack.eithernet.integration.retrofit.ApiResultCallAdapterFactory
import com.slack.eithernet.integration.retrofit.ApiResultConverterFactory
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * Builder for [VisualCrossingService] for testing.
 */
object VisualCrossingServiceBuilder {
    private val okHttpClient = OkHttpClient.Builder().build()

    fun provideVisualCrossingService(baseUrl: HttpUrl): VisualCrossingService {
        val retrofit =
            Retrofit
                .Builder()
                .baseUrl(baseUrl)
                .addConverterFactory(ApiResultConverterFactory)
                .addCallAdapterFactory(ApiResultCallAdapterFactory)
                .addConverterFactory(MoshiConverterFactory.create())
                .client(okHttpClient)
                .build()

        return retrofit.create(VisualCrossingService::class.java)
    }
}
