package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yet1other.bit.database.AppDatabase

/** Apple targets (iOS, later macOS): the system SQLite (the `-lsqlite3` trap is recorded in ADR-006). */
fun nativeDatabaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory { _ ->
    runCatching {
        NativeSqliteDriver(
            AppDatabase.Schema.synchronous(),
            DATABASE_NAME,
            // Foreign keys are off unless enabled on every connection; the schema's REFERENCES need them on.
            onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(foreignKeyConstraints = true)) },
        )
    }.fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })
}
