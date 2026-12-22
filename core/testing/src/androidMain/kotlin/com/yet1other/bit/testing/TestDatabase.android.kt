package com.yet1other.bit.testing

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DriverResult
import java.util.Properties

actual fun inMemoryDatabaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory {
    // Foreign keys on, as in the app's drivers.
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
    DriverResult.Ok(driver.also { AppDatabase.Schema.synchronous().create(it) })
}
