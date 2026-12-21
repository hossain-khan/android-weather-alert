package dev.hossain.weatheralert.di

import android.content.Context
import androidx.room.Room
import dev.hossain.weatheralert.db.AlertDao
import dev.hossain.weatheralert.db.AlertHistoryDao
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.db.CityDao
import dev.hossain.weatheralert.db.CityForecastDao
import dev.hossain.weatheralert.db.migration.DatabaseMigrations
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Builds the app database with the complete migration chain.
 *
 * Deliberately does **not** enable destructive fallback: a missing migration should fail
 * loudly in development/testing instead of silently deleting user alerts and the seeded
 * city catalogue.
 *
 * Exposed to internal tests so production wiring can be exercised directly.
 */
internal const val APP_DATABASE_NAME = "app.db"

internal fun buildAppDatabase(
    context: Context,
    databaseName: String = APP_DATABASE_NAME,
): AppDatabase =
    Room
        .databaseBuilder(context, AppDatabase::class.java, databaseName)
        .createFromAsset(databaseFilePath = "alertapp.db")
        .addMigrations(*DatabaseMigrations.ALL)
        .build()

@BindingContainer
object DatabaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabase(context: Context): AppDatabase = buildAppDatabase(context)

    @Provides
    fun provideCityDao(database: AppDatabase): CityDao = database.cityDao()

    @Provides
    fun provideAlertDao(database: AppDatabase): AlertDao = database.alertDao()

    @Provides
    fun provideCityForecastDao(database: AppDatabase): CityForecastDao = database.forecastDao()

    @Provides
    fun provideAlertHistoryDao(database: AppDatabase): AlertHistoryDao = database.alertHistoryDao()
}
