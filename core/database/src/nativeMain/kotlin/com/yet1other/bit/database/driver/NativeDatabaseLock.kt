package com.yet1other.bit.database.driver

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.ENOENT
import platform.posix.EPERM
import platform.posix.O_RDWR
import platform.posix.close
import platform.posix.errno
import platform.posix.open

/**
 * True while iOS keeps the database closed: the phone restarted and was not unlocked yet (ADR-007). The app then makes
 * no graph and asks again after the unlock; it never deletes or makes a database because of it. Ask only before the
 * database is opened: closing a file drops the locks this process holds on it, also SQLite's.
 *
 * [protectedDataAvailable] alone is not enough: it is also false on a phone that was unlocked once and is locked now,
 * where the database opens. So the file itself is asked first.
 */
fun nativeDatabaseLocked(protectedDataAvailable: () -> Boolean): Boolean =
    databaseLocked(nativeDatabasePath(), protectedDataAvailable)

/**
 * A file that cannot be opened for another reason, or that is no database, is not locked: it fails as it did before.
 */
internal fun databaseLocked(path: String, protectedDataAvailable: () -> Boolean): Boolean =
    when (openError(path)) {
        // iOS refuses a protected file with EPERM. A missing one cannot be made either before the first unlock.
        EPERM,
        ENOENT -> !protectedDataAvailable()
        else -> false
    }

/** The errno of opening [path] as SQLite does, for reading and writing, or 0. It creates and changes nothing. */
@OptIn(ExperimentalForeignApi::class)
private fun openError(path: String): Int {
    val file = open(path, O_RDWR)
    if (file < 0) return errno
    close(file)
    return 0
}
