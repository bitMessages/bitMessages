package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import cnames.structs.sqlite3_stmt
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.SQLITE_OPEN_READONLY
import co.touchlab.sqliter.sqlite3.SQLITE_ROW
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_column_int64
import co.touchlab.sqliter.sqlite3.sqlite3_finalize
import co.touchlab.sqliter.sqlite3.sqlite3_open_v2
import co.touchlab.sqliter.sqlite3.sqlite3_prepare_v2
import co.touchlab.sqliter.sqlite3.sqlite3_step
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/**
 * Reads the schema version of the app's database before [nativeDatabaseDriverFactory] opens it. Once per launch,
 * before the app graph exists.
 */
fun nativeDatabaseVersionCheck(): DatabaseVersionCheck = readStoredVersion(nativeDatabasePath()).check()

/**
 * Where NativeSqliteDriver keeps [DATABASE_NAME]: Application Support/databases. Built here because sqliter's own
 * `DatabaseFileContext.databasePath` creates the folder; the check writes nothing. A native test keeps the two equal.
 */
internal fun nativeDatabasePath(): String = "${nativeDatabaseFolder()}/$DATABASE_NAME"

internal fun nativeDatabaseFolder(): String {
    val support = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
    return "$support/databases"
}

/**
 * The SQLite C API through sqliter's own bindings (Kotlin/Native ships none for iOS), not sqliter's connections: those
 * always open read-write with CREATE, set the journal mode and run the version check that throws on a newer file.
 * This one is read-only, so it neither creates the file nor checkpoints the WAL on close.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun readStoredVersion(path: String): StoredVersion {
    if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return StoredVersion.Missing
    return memScoped {
        val db = alloc<CPointerVar<sqlite3>>()
        try {
            if (sqlite3_open_v2(path, db.ptr, SQLITE_OPEN_READONLY, null) != SQLITE_OK) return@memScoped StoredVersion.Unreadable
            val statement = alloc<CPointerVar<sqlite3_stmt>>()
            if (sqlite3_prepare_v2(db.value, "PRAGMA user_version".cstr, -1, statement.ptr, null) != SQLITE_OK) {
                return@memScoped StoredVersion.Unreadable
            }
            try {
                if (sqlite3_step(statement.value) == SQLITE_ROW) {
                    StoredVersion.Found(sqlite3_column_int64(statement.value, 0))
                } else {
                    StoredVersion.Unreadable
                }
            } finally {
                sqlite3_finalize(statement.value)
            }
        } finally {
            // Also after a failed open: SQLite hands back a handle that still has to be closed.
            sqlite3_close_v2(db.value)
        }
    }
}
