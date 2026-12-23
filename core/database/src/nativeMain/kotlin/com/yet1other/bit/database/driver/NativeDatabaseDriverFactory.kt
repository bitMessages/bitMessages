package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yet1other.bit.database.AppDatabase

/** Apple targets (iOS, later macOS): the system SQLite (the `-lsqlite3` trap is recorded in ADR-006). */
fun nativeDatabaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory { _ ->
    runCatching { nativeDriver() }.fold(onSuccess = { DriverResult.Ok(it) }, onFailure = { DriverResult.Failed(it) })
}

/** The app's driver; the tests give it a folder of their own as [basePath]. SQLite needs foreign keys turned on per connection. */
internal fun nativeDriver(basePath: String? = null) = NativeSqliteDriver(
    schema = AppDatabase.Schema.synchronous(),
    name = DATABASE_NAME,
    onConfiguration = {
        it.copy(extendedConfig = it.extendedConfig.copy(foreignKeyConstraints = true, basePath = basePath ?: it.extendedConfig.basePath))
    },
)
