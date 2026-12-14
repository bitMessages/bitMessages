package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.SqlDriver
import kotlin.jvm.JvmInline

/**
 * The single place that creates the SQL driver (architecture §2.7, ADR-006). Switching to SQLCipher (M11)
 * changes only the implementations: [androidDatabaseDriverFactory], [nativeDatabaseDriverFactory].
 */
fun interface DatabaseDriverFactory {
    /** [key] is null in this phase (plain SQLite, ADR-006). */
    fun create(key: DatabaseKey?): DriverResult
}

/** The future SQLCipher key (M11). Never logged, never stored in the database. */
@JvmInline
value class DatabaseKey(val bytes: ByteArray)

sealed interface DriverResult {
    data class Ok(val driver: SqlDriver) : DriverResult

    /** iOS before the first unlock (architecture §3.8). M1 never returns it (no background launch yet). */
    data object ProtectedDataUnavailable : DriverResult
    data class Failed(val cause: Throwable) : DriverResult
}

internal const val DATABASE_NAME = "app.db"

/** The database file and the side files SQLite keeps beside it, as suffixes of its path. */
internal val DATABASE_FILE_SUFFIXES = listOf("", "-wal", "-shm", "-journal")
