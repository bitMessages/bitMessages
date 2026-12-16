package com.yet1other.bit.data.saved

import com.yet1other.bit.domain.saved.SavedItem

/** Where the app puts back the Saved messages that an emergency wipe kept (ADR-052). */
fun interface SavedRestore {
    /**
     * Stores [items] as new rows and switches "Also erase Saved messages" off, unless the user has set it since. Once
     * per database: a second call changes nothing. A text that can never be stored is left out.
     */
    suspend fun restoreOnce(items: List<SavedItem>)
}
