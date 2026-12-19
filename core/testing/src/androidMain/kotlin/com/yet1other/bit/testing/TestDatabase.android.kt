package com.yet1other.bit.testing

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DriverResult
import java.util.Properties

actual fun inMemoryDatabaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory {
    val properties = Properties().apply { put("foreign_keys", "true") }
    DriverResult.Ok(
        // Match production drivers (Android, native): foreign keys are off unless enabled per connection.
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, properties).also { driver ->
            AppDatabase.Schema.synchronous().create(driver)
        },
    )
}
