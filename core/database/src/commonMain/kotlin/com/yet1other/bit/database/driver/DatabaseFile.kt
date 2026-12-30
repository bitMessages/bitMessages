package com.yet1other.bit.database.driver

/**
 * `app.db` before anything opens it for writing. Both calls block and change nothing: no file, no migration, no
 * checkpoint.
 */
interface DatabaseFile {
    fun header(): DatabaseHeader

    /** Reads the schema version over a read-only connection of its own. Only for a file that is there. */
    fun version(key: DatabaseKey): StoredVersion
}

/** What the first [SIZE] bytes of the file say. */
enum class DatabaseHeader {
    /** No file, or an empty one: SQLite was stopped before its first write, and nothing is in it. */
    MISSING,

    /** SQLite's own header: a database from before the encryption. */
    PLAINTEXT,

    /** Anything else. An encrypted database starts with its random salt, so only the key can tell more. */
    ENCRYPTED,

    /** The system does not give the file now. */
    REFUSED;

    internal companion object {
        const val SIZE = 16
        private val SQLITE = "SQLite format 3\u0000".encodeToByteArray()

        /** [start] is at most the first [SIZE] bytes of the file. */
        fun of(start: ByteArray): DatabaseHeader =
            when {
                start.isEmpty() -> MISSING
                start.contentEquals(SQLITE) -> PLAINTEXT
                else -> ENCRYPTED
            }
    }
}

/** What an encrypted file says about its schema. */
sealed interface StoredVersion {
    data class Found(val version: Long) : StoredVersion

    /**
     * SQLite was stopped in the middle of a write that only a writable connection can take back. The key is not proven,
     * the driver does it.
     */
    data object LeftToDriver : StoredVersion

    /** A wrong key or a damaged file; SQLCipher cannot tell them apart. No later try helps. */
    data object Unreadable : StoredVersion

    /**
     * The file was not given (an I/O error, a lock, no memory). A later try may help, so it is never said to be
     * unreadable.
     */
    data object Refused : StoredVersion

    companion object {
        /** [code] is the name of SQLite's error code, also an extended one. */
        internal fun ofError(code: String): StoredVersion =
            when {
                code.startsWith("SQLITE_NOTADB") || code.startsWith("SQLITE_CORRUPT") -> Unreadable
                code.startsWith("SQLITE_READONLY") -> LeftToDriver
                else -> Refused
            }
    }
}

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
