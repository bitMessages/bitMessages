package com.yet1other.bit.database.driver

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yet1other.bit.database.AppDatabase
import kotlin.concurrent.Volatile
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

/**
 * SQLCipher under SQLDelight's Android driver (ADR-006), in WAL mode. [key] stays with the driver: its pool opens
 * connections later too.
 */
fun androidDatabaseDriverFactory(context: Context, key: DatabaseKey): DatabaseDriverFactory = DatabaseDriverFactory {
    runCatching { encryptedDriver(context, DATABASE_NAME, key) }
        .fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })
}

internal fun encryptedDriver(context: Context, name: String, key: DatabaseKey): SqlDriver {
    loadSqlCipher()
    val callback = AppCallback()
    val driver =
        AndroidSqliteDriver(
            AppDatabase.Schema.synchronous(),
            context,
            name,
            factory = { AppOpenHelper(it, key.raw()) },
            callback = callback,
        )
    return AndroidTransactions(driver) {
        callback.opened
            ?: run {
                // The driver opens the file at its first statement and keeps its database to itself.
                driver.executeQuery(null, "PRAGMA user_version", { QueryResult.Unit }, 0)
                checkNotNull(callback.opened) { "the database is open" }
            }
    }
}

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
 * What a connection does when it meets a damaged page: nothing. The statement fails all the same, and [DatabaseGate]
 * hears of it. SQLCipher's default handler deletes the file, except in a library with the codec (read in 4.22.0), and
 * it writes the path to the log. Only the user erases (ADR-006).
 */
internal object KeepsTheFile : DatabaseErrorHandler {
    override fun onCorruption(database: SQLiteDatabase, exception: SQLiteException) = Unit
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

/** What each connection needs before the schema is made or migrated. */
private class AppCallback : AndroidSqliteDriver.Callback(AppDatabase.Schema.synchronous()) {
    /** The database of the driver, once it is open. */
    @Volatile
    var opened: SupportSQLiteDatabase? = null
        private set

    override fun onConfigure(db: SupportSQLiteDatabase) {
        checkCipher(db.query("PRAGMA cipher_version").use(Cursor::firstText))
        // SQLite needs foreign keys turned on per connection; here also before a migration runs.
        db.setForeignKeyConstraintsEnabled(true)
        // Android's pool sets NORMAL with WAL, and then a commit can be lost with the power. Here a commit is on disk
        // before the radio
        // says anything (ADR-009). One connection writes, and it is this one.
        db.execSQL("PRAGMA synchronous = FULL")
        super.onConfigure(db)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        opened = db
    }
}
