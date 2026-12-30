package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import cnames.structs.sqlite3_stmt
import co.touchlab.sqliter.interop.SqliteErrorType
import co.touchlab.sqliter.sqlite3.SQLITE_DONE
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.SQLITE_OPEN_READONLY
import co.touchlab.sqliter.sqlite3.SQLITE_ROW
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_column_count
import co.touchlab.sqliter.sqlite3.sqlite3_column_text
import co.touchlab.sqliter.sqlite3.sqlite3_finalize
import co.touchlab.sqliter.sqlite3.sqlite3_open_v2
import co.touchlab.sqliter.sqlite3.sqlite3_prepare_v2
import co.touchlab.sqliter.sqlite3.sqlite3_step
import com.yet1other.bit.database.sqlcipher.sqlite3_key
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.refTo
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKStringFromUtf8
import kotlinx.cinterop.value

/** SQLite said no. The code only: no statement, no value, no path. */
internal class SqliteRefused(code: Int) : IllegalStateException("SQLite: ${nameOf(code)}") {
    val code: String = nameOf(code)
}

private fun nameOf(code: Int): String =
    SqliteErrorType.entries.find { it.code == code and 0xFF }?.name ?: "SQLITE_$code"

/**
 * The SQLite C API through sqliter's own bindings (Kotlin/Native ships none for iOS), not sqliter's connections: those
 * always open read-write with CREATE, set the journal mode and run the version check that throws on a newer file. This
 * one is read-only, so it neither creates the file nor checkpoints the WAL on close. Throws [SqliteRefused].
 */
@OptIn(ExperimentalForeignApi::class)
internal fun <T> readOnly(path: String, key: DatabaseKey, read: (CPointer<sqlite3>) -> T): T = memScoped {
    val db = alloc<CPointerVar<sqlite3>>()
    try {
        val opened = sqlite3_open_v2(path, db.ptr, SQLITE_OPEN_READONLY, null)
        val connection = db.value
        if (opened != SQLITE_OK || connection == null) throw SqliteRefused(opened)
        unlock(connection, key)
        read(connection)
    } finally {
        // Also after a failed open: SQLite hands back a handle that still has to be closed.
        sqlite3_close_v2(db.value)
    }
}

/**
 * Gives [db] its key, the first thing on every connection, through the C function and not as `PRAGMA key`: sqliter puts
 * a statement that failed into its error text. SQLCipher takes any key here; a wrong one shows at the first read. Plain
 * SQLite has no such function, so an app linked to it does not even link; that it answers with a version is checked all
 * the same.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun unlock(db: CPointer<sqlite3>, key: DatabaseKey) {
    val raw = key.raw()
    val result = sqlite3_key(db, raw.refTo(0), raw.size)
    raw.fill(0)
    if (result != SQLITE_OK) throw SqliteRefused(result)
    checkCipher(rows(db, "PRAGMA cipher_version").singleOrNull()?.single())
}

/** Every row of [sql] as text. */
@OptIn(ExperimentalForeignApi::class)
internal fun rows(db: CPointer<sqlite3>, sql: String): List<List<String?>> = memScoped {
    val statement = alloc<CPointerVar<sqlite3_stmt>>()
    val prepared = sqlite3_prepare_v2(db, sql.cstr, -1, statement.ptr, null)
    if (prepared != SQLITE_OK) throw SqliteRefused(prepared)
    try {
        buildList {
            var step = sqlite3_step(statement.value)
            while (step == SQLITE_ROW) {
                add(List(sqlite3_column_count(statement.value)) { text(statement.value, it) })
                step = sqlite3_step(statement.value)
            }
            if (step != SQLITE_DONE) throw SqliteRefused(step)
        }
    } finally {
        sqlite3_finalize(statement.value)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun text(statement: CPointer<sqlite3_stmt>?, column: Int): String? =
    sqlite3_column_text(statement, column)?.reinterpret<ByteVar>()?.toKStringFromUtf8()
