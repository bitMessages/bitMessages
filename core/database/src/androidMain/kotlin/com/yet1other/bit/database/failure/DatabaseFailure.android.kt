package com.yet1other.bit.database.failure

import android.database.sqlite.SQLiteAccessPermException
import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.database.sqlite.SQLiteTableLockedException
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException

/**
 * Newer Android versions and JDBC have the exact code in the message, older ones only the number: there the class says
 * it.
 */
internal actual fun Exception.platformDatabaseCode(): String? =
    codeInMessage()
        ?: when (this) {
            is SQLiteNotADatabaseException -> "SQLITE_NOTADB"
            is SQLiteFullException -> "SQLITE_FULL"
            is SQLiteDiskIOException -> "SQLITE_IOERR"
            is SQLiteDatabaseLockedException -> "SQLITE_BUSY"
            is SQLiteTableLockedException -> "SQLITE_LOCKED"
            is SQLiteReadOnlyDatabaseException -> "SQLITE_READONLY"
            is SQLiteCantOpenDatabaseException -> "SQLITE_CANTOPEN"
            is SQLiteAccessPermException -> "SQLITE_PERM"
            is SQLiteOutOfMemoryException -> "SQLITE_NOMEM"
            is SQLiteDatabaseCorruptException -> "SQLITE_CORRUPT"
            else -> null
        }
