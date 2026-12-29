package com.yet1other.bit.database.driver

import android.content.Context
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.database.saved.savedToKeep
import java.io.File
import java.io.IOException

/**
 * Emergency wipe, step 3 (architecture §6.6): removes the app's database and its side files. The open connection is
 * not closed: unlinking leaves it writing to files that no longer have a name, so whatever still runs cannot crash on a
 * closed driver, and the next process opens an empty database. Erasing what is already gone succeeds.
 */
fun deleteAndroidDatabase(context: Context) = deleteDatabaseFiles(context.getDatabasePath(DATABASE_NAME))

/**
 * [database] first, then its `-wal`, `-shm` and `-journal` files. Throws if any of them is still there afterwards.
 * While `app.db` exists a resumed wipe reads the user's choice from it (ADR-052), so its side files stay until it is
 * gone: without its WAL it could show an older choice. Side files left alone by a crash go on the next run, before
 * anything can make a new database beside them.
 */
internal fun deleteDatabaseFiles(database: File) {
    if (!gone(database)) throw IOException("database not deleted")
    val left = DATABASE_SIDE_FILE_SUFFIXES.count { !gone(File(database.path + it)) }
    if (left > 0) throw IOException("$left database side files not deleted")
}

private fun gone(file: File): Boolean = !file.exists() || file.delete() || !file.exists()

/** False once a wipe has deleted the database. */
fun androidDatabaseExists(context: Context): Boolean = context.getDatabasePath(DATABASE_NAME).exists()

/**
 * [savedToKeep] over a read-only connection of its own, closed before this returns. It never creates, migrates or
 * checkpoints the file, and its error handler leaves a corrupt one alone. Blocking; throws when it cannot be read.
 */
fun androidSavedToKeep(context: Context, key: DatabaseKey): List<SavedToKeep>? =
    openReadOnly(context.getDatabasePath(DATABASE_NAME).path, key).use { database ->
        savedToKeep { sql ->
            database.rawQuery(sql, null as Array<String>?).use { cursor ->
                buildList { while (cursor.moveToNext()) add(List(cursor.columnCount) { cursor.getString(it) }) }
            }
        }
    }
