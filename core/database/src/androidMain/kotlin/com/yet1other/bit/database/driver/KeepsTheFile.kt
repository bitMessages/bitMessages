package com.yet1other.bit.database.driver

import android.database.sqlite.SQLiteException
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * What a connection does when it meets a damaged page: nothing. The statement fails all the same, and [DatabaseGate]
 * hears of it. SQLCipher's default handler deletes the file, except in a library with the codec (read in 4.22.0), and
 * it writes the path to the log. Only the user erases (ADR-006).
 */
internal object KeepsTheFile : DatabaseErrorHandler {
    override fun onCorruption(database: SQLiteDatabase, exception: SQLiteException) = Unit
}
