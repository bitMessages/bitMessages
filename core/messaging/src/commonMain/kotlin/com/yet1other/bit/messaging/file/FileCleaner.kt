package com.yet1other.bit.messaging.file

import com.yet1other.bit.database.failure.databaseCallUntilDone
import com.yet1other.bit.database.failure.readAgain
import com.yet1other.bit.database.file.FileDao
import com.yet1other.bit.media.file.FileStore

/**
 * Deletes from the disk the files that no row names any more (ADR-049 §4): at the start what a crash left, then each one whose row goes, however it
 * goes. The row first, so a crash between the two leaves a file nobody can read, never a row without its file.
 */
internal class FileCleaner(private val rows: FileDao, private val store: FileStore) {
    /** Does not return. */
    suspend fun run() {
        store.keepOnly(databaseCallUntilDone("read the names of the stored files") { rows.storedNames() })
        rows.left().readAgain("read the files to delete").collect { names ->
            if (names.isEmpty()) return@collect
            store.delete(names)
            databaseCallUntilDone("forget the deleted files") { rows.forgetLeft(names) }
        }
    }
}
