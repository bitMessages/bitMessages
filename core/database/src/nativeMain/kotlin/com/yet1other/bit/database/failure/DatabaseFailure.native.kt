package com.yet1other.bit.database.failure

import co.touchlab.sqliter.interop.SQLiteExceptionErrorCode

internal actual fun Exception.platformDatabaseCode(): String? =
    (this as? SQLiteExceptionErrorCode)?.let { e -> runCatching { e.errorType.name }.getOrNull() }
