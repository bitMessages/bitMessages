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
