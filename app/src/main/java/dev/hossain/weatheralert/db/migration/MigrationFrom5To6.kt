package dev.hossain.weatheralert.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from database version 5 to version 6.
 *
 * Version 6 introduced the `alert_id` foreign key on `city_forecasts` and renamed
 * `cityId` to `city_id`. Version 5 forecasts were cached per city and have no alert id.
 *
 * Copying old rows with the default `alert_id = 0` would create orphan foreign keys that
 * Room's generated `foreignKeyCheck` rejects. Instead this migration:
 *  - maps each forecast to the lowest alert id for the same city;
 *  - drops forecasts for cities that no longer have an alert (they are disposable cache rows).
 *
 * This replaces the previous `AutoMigration(5, 6)` + spec, which also added an undeclared
 * `notes` column and failed schema validation.
 */
internal object MigrationFrom5To6 : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `_new_city_forecasts` (
                `forecast_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `city_id` INTEGER NOT NULL,
                `alert_id` INTEGER NOT NULL DEFAULT 0,
                `latitude` REAL NOT NULL,
                `longitude` REAL NOT NULL,
                `dailyCumulativeSnow` REAL NOT NULL,
                `nextDaySnow` REAL NOT NULL,
                `dailyCumulativeRain` REAL NOT NULL,
                `nextDayRain` REAL NOT NULL,
                `forecastSourceService` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `hourlyPrecipitation` TEXT NOT NULL DEFAULT '[]',
                FOREIGN KEY(`alert_id`) REFERENCES `alerts`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            INSERT INTO `_new_city_forecasts` (
                `forecast_id`,
                `city_id`,
                `alert_id`,
                `latitude`,
                `longitude`,
                `dailyCumulativeSnow`,
                `nextDaySnow`,
                `dailyCumulativeRain`,
                `nextDayRain`,
                `forecastSourceService`,
                `created_at`,
                `hourlyPrecipitation`
            )
            SELECT
                f.`forecast_id`,
                f.`cityId`,
                (SELECT MIN(a.`id`) FROM `alerts` AS a WHERE a.`city_id` = f.`cityId`),
                f.`latitude`,
                f.`longitude`,
                f.`dailyCumulativeSnow`,
                f.`nextDaySnow`,
                f.`dailyCumulativeRain`,
                f.`nextDayRain`,
                f.`forecastSourceService`,
                f.`created_at`,
                f.`hourlyPrecipitation`
            FROM `city_forecasts` AS f
            WHERE EXISTS (
                SELECT 1 FROM `alerts` AS a WHERE a.`city_id` = f.`cityId`
            )
            """.trimIndent(),
        )

        db.execSQL("DROP TABLE `city_forecasts`")
        db.execSQL("ALTER TABLE `_new_city_forecasts` RENAME TO `city_forecasts`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_city_forecasts_alert_id` " +
                "ON `city_forecasts` (`alert_id`)",
        )
    }
}
