package com.yet1other.bit.database.driver

import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.database.saved.savedToKeep
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.ENOENT
import platform.posix.F_OK
import platform.posix.access
import platform.posix.errno
import platform.posix.unlink

/**
 * Emergency wipe, step 3 (architecture §6.6): removes the app's database and its side files. The open connection is not
 * closed: unlinking leaves it writing to files that no longer have a name, so whatever still runs cannot crash on a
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

@OptIn(ExperimentalForeignApi::class) private fun gone(path: String): Boolean = unlink(path) == 0 || errno == ENOENT

/** False once a wipe has deleted the database; true when that is not certain. */
fun nativeDatabaseExists(): Boolean = databaseExists(nativeDatabasePath())

@OptIn(ExperimentalForeignApi::class)
internal fun databaseExists(path: String): Boolean = access(path, F_OK) == 0 || errno != ENOENT

/**
 * [savedToKeep] over a read-only connection of its own, closed before this returns. It never creates, migrates or
 * checkpoints the file. Blocking; throws when it cannot be read.
 */
fun nativeSavedToKeep(key: DatabaseKey): List<SavedToKeep>? = readSavedToKeep(nativeDatabasePath(), key)

@OptIn(ExperimentalForeignApi::class)
internal fun readSavedToKeep(path: String, key: DatabaseKey): List<SavedToKeep>? =
    readOnly(path, key) { db -> savedToKeep { sql -> rows(db, sql) } }
