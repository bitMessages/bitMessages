package com.yet1other.bit.database.failure

/** Android and JDBC have it in the message. */
internal actual fun Exception.platformDatabaseCode(): String? = null
