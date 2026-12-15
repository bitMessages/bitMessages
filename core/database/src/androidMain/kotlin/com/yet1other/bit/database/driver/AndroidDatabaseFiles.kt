package com.yet1other.bit.database.driver

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Emergency wipe, step 3 (architecture §6.6): removes the app's database and its side files. The open connection is
 * not closed: unlinking leaves it writing to files that no longer have a name, so whatever still runs cannot crash on a
 * closed driver, and the next process opens an empty database. Erasing what is already gone succeeds.
 */
fun deleteAndroidDatabase(context: Context) = deleteDatabaseFiles(context.getDatabasePath(DATABASE_NAME))

/** [database] and its `-wal`, `-shm` and `-journal` files. Throws if any of them is still there afterwards. */
internal fun deleteDatabaseFiles(database: File) {
    val left = DATABASE_FILE_SUFFIXES
        .map { File(database.path + it) }
        .filter { it.exists() && !it.delete() && it.exists() }
    if (left.isNotEmpty()) throw IOException("${left.size} database files not deleted")
}
