package com.yet1other.bit.database.driver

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
