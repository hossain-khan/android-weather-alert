package com.openmeteo.api.di

import com.openmeteo.api.OpenMeteoService
import com.openmeteo.api.OpenMeteoServiceImpl
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Metro DI module for OpenMeteo service.
 * Uses @ContributesTo and @BindingContainer to automatically contribute bindings to the app graph.
 */
@ContributesTo(AppScope::class)
@BindingContainer
object OpenMeteoModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoService(): OpenMeteoService = OpenMeteoServiceImpl()
}
