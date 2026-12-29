package com.yet1other.bit.database.driver

import com.yet1other.bit.database.AppDatabase

/** `app.db` before anything opens it for writing. Both calls block and change nothing: no file, no migration, no checkpoint. */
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
    REFUSED,
    ;

    internal companion object {
        const val SIZE = 16
        private val SQLITE = "SQLite format 3\u0000".encodeToByteArray()

        /** [start] is at most the first [SIZE] bytes of the file. */
        fun of(start: ByteArray): DatabaseHeader = when {
            start.isEmpty() -> MISSING
            start.contentEquals(SQLITE) -> PLAINTEXT
            else -> ENCRYPTED
        }
    }
}

/** What an encrypted file says about its schema. */
sealed interface StoredVersion {
    data class Found(val version: Long) : StoredVersion

    /** SQLite was stopped in the middle of a write that only a writable connection can take back. The key is not proven, the driver does it. */
    data object LeftToDriver : StoredVersion

    /** A wrong key or a damaged file; SQLCipher cannot tell them apart. No later try helps. */
    data object Unreadable : StoredVersion

    /** The file was not given (an I/O error, a lock, no memory). A later try may help, so it is never said to be unreadable. */
    data object Refused : StoredVersion

    companion object {
        /** [code] is the name of SQLite's error code, also an extended one. */
        internal fun ofError(code: String): StoredVersion = when {
            code.startsWith("SQLITE_NOTADB") || code.startsWith("SQLITE_CORRUPT") -> Unreadable
            code.startsWith("SQLITE_READONLY") -> LeftToDriver
            else -> Refused
        }
    }
}

/**
 * Whether this build knows the schema of the file, decided before the app graph, the identity or the mesh service touches it. A build older
 * than the file would crash in the driver ("Can't downgrade database"), so the app shows one screen instead and starts nothing else.
 */
sealed interface DatabaseVersionCheck {
    /** No file yet (first launch), the same schema, or an older one, which the driver migrates. */
    data object CanOpen : DatabaseVersionCheck

    /** Saved by a newer build. Nothing may open the file: not migrated, not renamed, not deleted. */
    data class NewerThanApp(val stored: Long, val supported: Long) : DatabaseVersionCheck
}

fun checkVersion(stored: Long, supported: Long = AppDatabase.Schema.version): DatabaseVersionCheck =
    if (stored > supported) DatabaseVersionCheck.NewerThanApp(stored, supported) else DatabaseVersionCheck.CanOpen
