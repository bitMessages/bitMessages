package com.yet1other.bit.database.driver

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.ENOENT
import platform.posix.errno
import platform.posix.unlink

/**
 * Emergency wipe, step 3 (architecture §6.6): removes the app's database and its side files. The open connection is
 * not closed: unlinking leaves it writing to files that no longer have a name, so whatever still runs cannot crash on a
 * closed driver, and the next graph opens an empty database. Erasing what is already gone succeeds.
 */
fun deleteNativeDatabase() = deleteDatabaseFiles(nativeDatabasePath())

/** [path] and its `-wal`, `-shm` and `-journal` files. Throws if any of them could not be removed. */
@OptIn(ExperimentalForeignApi::class)
internal fun deleteDatabaseFiles(path: String) {
    val left = DATABASE_FILE_SUFFIXES.count { unlink(path + it) != 0 && errno != ENOENT }
    check(left == 0) { "$left database files not deleted" }
}
