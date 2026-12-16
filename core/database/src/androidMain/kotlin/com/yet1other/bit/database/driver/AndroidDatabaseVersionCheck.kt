package com.yet1other.bit.database.driver

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Reads the schema version of the app's database before [androidDatabaseDriverFactory] opens it. Main thread, once
 * per process, before the app graph exists.
 */
fun androidDatabaseVersionCheck(context: Context): DatabaseVersionCheck =
    readStoredVersion(context.getDatabasePath(DATABASE_NAME), ::readUserVersionReadOnly).check()

/** [read] gets the path of an existing file; anything it throws makes the file [StoredVersion.Unreadable]. */
internal fun readStoredVersion(file: File, read: (path: String) -> Long): StoredVersion {
    // Opening a missing path would create it; a first launch leaves the file to the driver.
    if (!file.isFile) return StoredVersion.Missing
    return try {
        StoredVersion.Found(read(file.path))
    } catch (_: Exception) {
        StoredVersion.Unreadable
    }
}

/**
 * Without SQLiteOpenHelper there is no onUpgrade or onDowngrade step. A read-only connection sets no journal mode,
 * writes no locale table and does not checkpoint the WAL on close. The error handler does nothing: the default one
 * deletes a file it finds corrupt.
 */
internal fun openReadOnly(path: String): SQLiteDatabase =
    SQLiteDatabase.openDatabase(
        path,
        null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        DatabaseErrorHandler { },
    )

private fun readUserVersionReadOnly(path: String): Long = openReadOnly(path).use { it.version.toLong() }
