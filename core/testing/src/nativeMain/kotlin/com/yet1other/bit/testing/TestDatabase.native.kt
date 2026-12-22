package com.yet1other.bit.testing

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.cash.sqldelight.driver.native.wrapConnection
import co.touchlab.sqliter.DatabaseConfiguration
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DriverResult

/** As SQLDelight's `inMemoryDriver`, with foreign keys on, as in the app's drivers. */
actual fun inMemoryDatabaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory {
    val schema = AppDatabase.Schema.synchronous()
    DriverResult.Ok(
        NativeSqliteDriver(
            DatabaseConfiguration(
                name = null,
                version = schema.version.toInt(),
                create = { connection -> wrapConnection(connection) { schema.create(it) } },
                inMemory = true,
                extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true),
            ),
        ),
    )
}
