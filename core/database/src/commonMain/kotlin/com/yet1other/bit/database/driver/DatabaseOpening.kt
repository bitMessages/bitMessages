package com.yet1other.bit.database.driver

/**
 * What a launch does with the database (ADR-006 §4), decided before the app graph, the identity or the mesh service
 * touches it. Without [Ready] nothing may open the file: not migrated, not renamed, not deleted.
 */
sealed interface DatabaseOpening {
    /** Open it, or make it, with [key]. A file with an older schema is migrated by the driver. */
    class Ready(val key: DatabaseKey) : DatabaseOpening

    /** Saved by a newer build, on which the driver would crash ("Can't downgrade database"). */
    data class Newer(val stored: Long, val supported: Long) : DatabaseOpening

    /** The key store or the file is not given now, for example before the first unlock. Nothing was made; ask again. */
    data object TryAgain : DatabaseOpening

    /** Nobody can read this file any more. Only an erase, which the user has to ask for, leads on. */
    data class Unreadable(val reason: Reason) : DatabaseOpening

    enum class Reason {
        /** The file is there, the key store was read and has no key. */
        NO_KEY,

        /** The entry of the key is damaged, or its platform key is gone. */
        DAMAGED_KEY,

        /** The key does not open the file, or the file is damaged. */
        WRONG_KEY_OR_DAMAGED_FILE,

        /** A database from before the encryption. */
        PLAINTEXT,
    }
}
