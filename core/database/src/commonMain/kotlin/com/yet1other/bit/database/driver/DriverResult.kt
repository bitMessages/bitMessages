package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.SqlDriver

sealed interface DriverResult {
    data class Ok(val driver: SqlDriver) : DriverResult

    /** iOS before the first unlock (architecture §3.8). No driver returns it: the app asks before it makes one. */
    data object ProtectedDataUnavailable : DriverResult

    data class Failed(val cause: Throwable) : DriverResult
}
