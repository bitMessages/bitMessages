package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import cnames.structs.sqlite3_stmt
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
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.database.saved.savedToKeep
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKStringFromUtf8
import kotlinx.cinterop.value
import platform.posix.ENOENT
import platform.posix.F_OK
import platform.posix.access
import platform.posix.errno
import platform.posix.unlink

/**
 * Emergency wipe, step 3 (architecture §6.6): removes the app's database and its side files. The open connection is
 * not closed: unlinking leaves it writing to files that no longer have a name, so whatever still runs cannot crash on a
 * closed driver, and the next graph opens an empty database. Erasing what is already gone succeeds.
 */
fun deleteNativeDatabase() = deleteDatabaseFiles(nativeDatabasePath())

/**
 * [path] first, then its `-wal`, `-shm` and `-journal` files. Throws if any of them could not be removed. While
 * `app.db` exists a resumed wipe reads the user's choice from it (ADR-052), so its side files stay until it is gone:
 * without its WAL it could show an older choice. Side files left alone by a crash go on the next run, before anything
 * can make a new database beside them.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun deleteDatabaseFiles(path: String) {
    check(gone(path)) { "database not deleted" }
    val left = DATABASE_SIDE_FILE_SUFFIXES.count { !gone(path + it) }
    check(left == 0) { "$left database side files not deleted" }
}

@OptIn(ExperimentalForeignApi::class)
private fun gone(path: String): Boolean = unlink(path) == 0 || errno == ENOENT

/** False once a wipe has deleted the database; true when that is not certain. */
fun nativeDatabaseExists(): Boolean = databaseExists(nativeDatabasePath())

@OptIn(ExperimentalForeignApi::class)
internal fun databaseExists(path: String): Boolean = access(path, F_OK) == 0 || errno != ENOENT

/**
 * [savedToKeep] over a read-only connection of its own, closed before this returns. It never creates, migrates or
 * checkpoints the file. Blocking; throws when it cannot be read.
 */
fun nativeSavedToKeep(): List<SavedToKeep>? = readSavedToKeep(nativeDatabasePath())

@OptIn(ExperimentalForeignApi::class)
internal fun readSavedToKeep(path: String): List<SavedToKeep>? = memScoped {
    val db = alloc<CPointerVar<sqlite3>>()
    try {
        check(sqlite3_open_v2(path, db.ptr, SQLITE_OPEN_READONLY, null) == SQLITE_OK) { "database not opened" }
        savedToKeep { sql -> rows(db.value, sql) }
    } finally {
        // Also after a failed open: SQLite hands back a handle that still has to be closed.
        sqlite3_close_v2(db.value)
    }
}

/** Every row of [sql] as text. No message names the statement or a value. */
@OptIn(ExperimentalForeignApi::class)
private fun rows(db: CPointer<sqlite3>?, sql: String): List<List<String?>> = memScoped {
    val statement = alloc<CPointerVar<sqlite3_stmt>>()
    check(sqlite3_prepare_v2(db, sql.cstr, -1, statement.ptr, null) == SQLITE_OK) { "statement not prepared" }
    try {
        buildList {
            var step = sqlite3_step(statement.value)
            while (step == SQLITE_ROW) {
                add(List(sqlite3_column_count(statement.value)) { text(statement.value, it) })
                step = sqlite3_step(statement.value)
            }
            check(step == SQLITE_DONE) { "statement not finished" }
        }
    } finally {
        sqlite3_finalize(statement.value)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun text(statement: CPointer<sqlite3_stmt>?, column: Int): String? =
    sqlite3_column_text(statement, column)?.reinterpret<ByteVar>()?.toKStringFromUtf8()
