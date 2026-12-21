package dev.hossain.weatheralert.ui.devtools

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import dev.hossain.weatheralert.db.AppDatabase
import dev.hossain.weatheralert.di.APP_DATABASE_NAME
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Information about the app's Room database file (including WAL sidecar files).
 */
data class DatabaseFileInfo(
    val path: String,
    val exists: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
)

/**
 * Result of exporting a database snapshot to shared Downloads.
 */
sealed interface DatabaseExportResult {
    data class Success(
        val displayLocation: String,
    ) : DatabaseExportResult

    data class Failure(
        val reason: String,
    ) : DatabaseExportResult
}

/**
 * Helper for inspecting and exporting the app's Room database.
 *
 * Resolves the real database file name from [APP_DATABASE_NAME] and exports a consistent
 * snapshot via MediaStore (scoped storage compatible) after checkpointing the WAL.
 */
@SingleIn(AppScope::class)
@Inject
class DevToolsDatabaseHelper
    constructor(
        private val context: Context,
        private val database: AppDatabase,
    ) {
        companion object {
            private const val EXPORT_SUBFOLDER = "WeatherAlertDevTools"
        }

        /**
         * Reads the database path, total size (main + WAL + SHM files), and latest modified time.
         */
        suspend fun getDatabaseFileInfo(): DatabaseFileInfo =
            withContext(Dispatchers.IO) {
                val dbFile = context.getDatabasePath(APP_DATABASE_NAME)
                val walFile = File("${dbFile.path}-wal")
                val shmFile = File("${dbFile.path}-shm")
                val files = listOf(dbFile, walFile, shmFile).filter { it.exists() }
                DatabaseFileInfo(
                    path = dbFile.absolutePath,
                    exists = dbFile.exists(),
                    sizeBytes = files.sumOf { it.length() },
                    lastModified = files.maxOfOrNull { it.lastModified() } ?: 0L,
                )
            }

        /**
         * Exports a WAL-safe snapshot of the database to
         * `Downloads/WeatherAlertDevTools/weather_alert_db_<timestamp>.db` using MediaStore.
         */
        suspend fun exportDatabaseToDownloads(): DatabaseExportResult =
            withContext(Dispatchers.IO) {
                val dbFile = context.getDatabasePath(APP_DATABASE_NAME)
                if (!dbFile.exists()) {
                    return@withContext DatabaseExportResult.Failure("Database file not found: ${dbFile.path}")
                }

                var tempFile: File? = null
                var insertedUri: Uri? = null
                try {
                    checkpointWal()

                    val exportDir = File(context.cacheDir, "db-export").apply { mkdirs() }
                    tempFile = File(exportDir, "snapshot-${System.currentTimeMillis()}.db")
                    dbFile.copyTo(target = tempFile, overwrite = true)

                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    val fileName = "weather_alert_db_$timestamp.db"
                    val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_SUBFOLDER"

                    val values =
                        ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, "application/vnd.sqlite3")
                            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }

                    val uri =
                        context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: return@withContext DatabaseExportResult.Failure("Could not create file in Downloads")
                    insertedUri = uri

                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        tempFile.inputStream().use { input -> input.copyTo(output) }
                    } ?: return@withContext DatabaseExportResult.Failure("Could not open Downloads file for writing")

                    val publishedValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    context.contentResolver.update(uri, publishedValues, null, null)

                    val displayLocation = "Downloads/$EXPORT_SUBFOLDER/$fileName"
                    Timber.tag("DevPortal").d("Database exported to $displayLocation (uri=$uri)")
                    DatabaseExportResult.Success(displayLocation)
                } catch (e: Exception) {
                    Timber.tag("DevPortal").e(e, "Failed to export database")
                    insertedUri?.let { uri ->
                        runCatching { context.contentResolver.delete(uri, null, null) }
                    }
                    DatabaseExportResult.Failure(e.message ?: e.javaClass.simpleName)
                } finally {
                    tempFile?.delete()
                }
            }

        private fun checkpointWal() {
            database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                check(cursor.moveToFirst()) { "WAL checkpoint returned no result" }
                val busy = cursor.getInt(0)
                val log = cursor.getInt(1)
                val checkpointed = cursor.getInt(2)
                Timber.tag("DevPortal").d(
                    "WAL checkpoint completed: busy=$busy, log=$log, checkpointed=$checkpointed",
                )
                check(busy == 0) {
                    "WAL checkpoint could not complete (busy=$busy, log=$log, checkpointed=$checkpointed); " +
                        "refusing to export a potentially inconsistent database snapshot"
                }
            }
        }
    }
