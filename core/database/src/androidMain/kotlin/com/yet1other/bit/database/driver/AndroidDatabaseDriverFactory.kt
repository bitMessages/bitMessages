package com.yet1other.bit.database.driver

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yet1other.bit.database.AppDatabase
import kotlin.concurrent.Volatile

fun androidDatabaseDriverFactory(context: Context): DatabaseDriverFactory = DatabaseDriverFactory { _ ->
    runCatching {
        val callback = AppCallback()
        val driver = AndroidSqliteDriver(
            AppDatabase.Schema.synchronous(),
            context,
            DATABASE_NAME,
            callback = callback,
        )
        AndroidTransactions(driver) {
            callback.opened ?: run {
                // The driver opens the file at its first statement and keeps its database to itself.
                driver.executeQuery(null, "PRAGMA user_version", { QueryResult.Unit }, 0)
                checkNotNull(callback.opened) { "the database is open" }
            }
        }
    }.fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })
}

/** SQLite needs foreign keys turned on per connection; here also before a migration runs. */
private class AppCallback : AndroidSqliteDriver.Callback(AppDatabase.Schema.synchronous()) {
    /** The database of the driver, once it is open. */
    @Volatile
    var opened: SupportSQLiteDatabase? = null
        private set

    override fun onConfigure(db: SupportSQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        super.onConfigure(db)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        opened = db
    }
}
