package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yet1other.bit.common.Log
import com.yet1other.bit.database.AppDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey

/** Apple targets (iOS, later macOS): SQLCipher, compiled in this module (ADR-006), under SQLDelight's native driver. */
fun nativeDatabaseDriverFactory(key: DatabaseKey): DatabaseDriverFactory = DatabaseDriverFactory {
    openNativeDatabase(nativeDatabaseFolder(), key)
}

/**
 * Opens the database in [folder], which is kept out of backups first (ADR-007): each launch and each new database after
 * a wipe pass here. A mark that cannot be set does not stop the app; the next launch tries again.
 */
internal fun openNativeDatabase(folder: String, key: DatabaseKey): DriverResult = runCatching {
    if (!excludeFromBackups(folder)) Log.w(TAG, "the database folder is not marked as excluded from backups")
    nativeDriver(folder, key)
}
    .fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })

/**
 * Marks [folder] itself, made here if it is missing, and not the files: Apple leaves out all that is in a marked
 * folder, while a file can lose its mark when it is saved. So SQLite's side files are covered too, and so is a database
 * made again after a wipe, which removes the files and leaves the folder.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun excludeFromBackups(folder: String): Boolean {
    NSFileManager.defaultManager.createDirectoryAtPath(
        folder,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    return NSURL.fileURLWithPath(folder, isDirectory = true)
        .setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
}

/**
 * The driver over the file in [folder], in WAL mode with `synchronous` FULL (both sqliter's and SQLite's defaults).
 * SQLite needs foreign keys turned on per connection, and [key] comes before any other statement on each: the pool
 * opens them later too.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun nativeDriver(folder: String, key: DatabaseKey) =
    NativeSqliteDriver(
        schema = AppDatabase.Schema.synchronous(),
        name = DATABASE_NAME,
        onConfiguration = {
            it.copy(
                extendedConfig = it.extendedConfig.copy(foreignKeyConstraints = true, basePath = folder),
                lifecycleConfig =
                    it.lifecycleConfig.copy(
                        onCreateConnection = { connection ->
                            try {
                                unlock(connection.getDbPointer(), key)
                            } catch (e: Exception) {
                                // Nobody else has it yet.
                                connection.close()
                                throw e
                            }
                        },
                    ),
            )
        },
    )

private const val TAG = "Database"
