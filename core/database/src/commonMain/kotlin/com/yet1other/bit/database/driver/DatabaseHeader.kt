package com.yet1other.bit.database.driver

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
