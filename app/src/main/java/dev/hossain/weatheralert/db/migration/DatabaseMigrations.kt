package dev.hossain.weatheralert.db.migration

import androidx.room.migration.Migration

/**
 * All manual migrations that must be registered with the Room database builder.
 *
 * Auto-migrations live on [dev.hossain.weatheralert.db.AppDatabase]; this list contains only
 * migrations that need custom data handling.
 */
internal object DatabaseMigrations {
    val ALL: Array<Migration> = arrayOf(MigrationFrom5To6, MigrationFrom8To9)
}
