package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.SqlDriver

/**
 * The single place that creates the SQL driver (architecture §2.7, ADR-006): [androidDatabaseDriverFactory] and
 * [nativeDatabaseDriverFactory], both over SQLCipher. They hold the key, so the app graph never sees one.
 */
fun interface DatabaseDriverFactory {
    fun create(): DriverResult
}

sealed interface DriverResult {
    data class Ok(val driver: SqlDriver) : DriverResult

    /** iOS before the first unlock (architecture §3.8). No driver returns it: the app asks before it makes one. */
    data object ProtectedDataUnavailable : DriverResult

    data class Failed(val cause: Throwable) : DriverResult
}

internal const val DATABASE_NAME = "app.db"

/** The side files SQLite keeps beside the database, as suffixes of its path. */
internal val DATABASE_SIDE_FILE_SUFFIXES = listOf("-wal", "-shm", "-journal")
