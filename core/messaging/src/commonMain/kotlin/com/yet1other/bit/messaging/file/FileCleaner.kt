package com.yet1other.bit.messaging.file

import com.yet1other.bit.database.failure.databaseCallUntilDone
import com.yet1other.bit.database.failure.readAgain
import com.yet1other.bit.database.file.FileDao
import com.yet1other.bit.media.file.FileStore
import kotlinx.coroutines.flow.first

/**
 * Deletes from the disk the files that no row names any more (ADR-049 §4): at the start what a crash left, then each
 * one whose row goes, however it goes. The row first, so a crash between the two leaves a file nobody can read, never a
 * row without its file.
 */
internal class FileCleaner(private val rows: FileDao, private val store: FileStore) {
    /** Does not return. */
    suspend fun run() {
        store.keepOnly(databaseCallUntilDone("read the names of the stored files") { rows.storedNames() })
        rows.left().readAgain("read the files to delete").collect { names ->
            store.deleteLeft(names) { gone ->
                databaseCallUntilDone("forget the deleted files") { rows.forgetLeft(gone) }
            }
        }
    }
}

/**
 * One turn of [FileCleaner], for a clear or a sweep while the mesh is off (ADR-063 §3). Both may do it at once: a name
 * is never used again, and what is gone is deleted once more for nothing.
 */
suspend fun FileStore.deleteLeft(rows: FileDao) {
    val names = rows.left().first()
    deleteLeft(names) { rows.forgetLeft(it) }
}

/** One that the disk does not delete stays on the list, for the next turn: only the list still knows it. */
private suspend inline fun FileStore.deleteLeft(names: List<String>, forget: (List<String>) -> Unit) {
    val gone = if (names.isEmpty()) emptySet() else delete(names)
    if (gone.isNotEmpty()) forget(gone.toList())
}
