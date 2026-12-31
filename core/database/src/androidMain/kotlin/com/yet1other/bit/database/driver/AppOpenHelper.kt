package com.yet1other.bit.database.driver

import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

/**
 * Opens `app.db` for the app, in place of SQLCipher's `SupportOpenHelperFactory`: that one has no place for an error
 * handler, and gets the default one.
 */
internal class AppOpenHelper(configuration: SupportSQLiteOpenHelper.Configuration, key: ByteArray) :
    SQLiteOpenHelper(
        configuration.context,
        configuration.name,
        key,
        null,
        configuration.callback.version,
        0,
        KeepsTheFile,
        AutoVacuum,
        true,
    ) {

    private val callback = configuration.callback

    override fun onConfigure(db: SQLiteDatabase) = callback.onConfigure(db)

    override fun onCreate(db: SQLiteDatabase) = callback.onCreate(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        callback.onUpgrade(db, oldVersion, newVersion)

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        callback.onDowngrade(db, oldVersion, newVersion)

    override fun onOpen(db: SQLiteDatabase) = callback.onOpen(db)
}

/**
 * A new file can give space back, when somebody asks (`PRAGMA incremental_vacuum`). Only a file without a page can
 * still choose this: after the key, and before the pool turns WAL on, which writes the first one. On an existing file
 * the statement would write for nothing, at every connection.
 */
private object AutoVacuum : SQLiteDatabaseHook {
    override fun preKey(connection: SQLiteConnection) = Unit

    override fun postKey(connection: SQLiteConnection) {
        if (connection.executeForLong("PRAGMA page_count", null, null) == 0L)
            connection.execute("PRAGMA auto_vacuum = INCREMENTAL", null, null)
    }
}
