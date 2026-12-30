package com.yet1other.bit.database.driver

/**
 * The single place that creates the SQL driver (architecture §2.7, ADR-006): [androidDatabaseDriverFactory] and
 * [nativeDatabaseDriverFactory], both over SQLCipher. They hold the key, so the app graph never sees one.
 */
fun interface DatabaseDriverFactory {
    fun create(): DriverResult
}

internal const val DATABASE_NAME = "app.db"

/** The side files SQLite keeps beside the database, as suffixes of its path. */
internal val DATABASE_SIDE_FILE_SUFFIXES = listOf("-wal", "-shm", "-journal")
