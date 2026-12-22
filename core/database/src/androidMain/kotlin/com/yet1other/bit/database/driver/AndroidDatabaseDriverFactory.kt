package com.yet1other.bit.database.driver

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yet1other.bit.database.AppDatabase

fun androidDatabaseDriverFactory(context: Context): DatabaseDriverFactory = DatabaseDriverFactory { _ ->
    runCatching {
        AndroidSqliteDriver(
            AppDatabase.Schema.synchronous(),
            context,
            DATABASE_NAME,
            callback = ForeignKeysCallback,
        )
    }.fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })
}

/** SQLite needs foreign keys turned on per connection; here also before a migration runs. */
private object ForeignKeysCallback : AndroidSqliteDriver.Callback(AppDatabase.Schema.synchronous()) {
    override fun onConfigure(db: SupportSQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        super.onConfigure(db)
    }
}
