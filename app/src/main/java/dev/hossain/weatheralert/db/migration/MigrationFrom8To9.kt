package dev.hossain.weatheralert.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from database version 8 to version 9.
 *
 * `alert_history.alert_id` becomes nullable and its foreign key changes from
 * `NO ACTION` to `ON DELETE SET NULL`. Room's auto-migrations cannot change a
 * foreign key action, so the table is rebuilt explicitly.
 *
 * Existing history rows are copied unchanged; when an alert is later deleted,
 * SQLite sets their `alert_id` to NULL and the denormalized history data remains.
 */
internal object MigrationFrom8To9 : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `_new_alert_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `alert_id` INTEGER,
                `triggered_at` INTEGER NOT NULL,
                `weather_value` REAL NOT NULL,
                `threshold_value` REAL NOT NULL,
                `city_name` TEXT NOT NULL,
                `alert_category` TEXT NOT NULL,
                FOREIGN KEY(`alert_id`) REFERENCES `alerts`(`id`)
                    ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            INSERT INTO `_new_alert_history` (
                `id`,
                `alert_id`,
                `triggered_at`,
                `weather_value`,
                `threshold_value`,
                `city_name`,
                `alert_category`
            )
            SELECT
                `id`,
                `alert_id`,
                `triggered_at`,
                `weather_value`,
                `threshold_value`,
                `city_name`,
                `alert_category`
            FROM `alert_history`
            """.trimIndent(),
        )

        db.execSQL("DROP TABLE `alert_history`")
        db.execSQL("ALTER TABLE `_new_alert_history` RENAME TO `alert_history`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_alert_history_alert_id` " +
                "ON `alert_history` (`alert_id`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_alert_history_triggered_at` " +
                "ON `alert_history` (`triggered_at`)",
        )
    }
}
