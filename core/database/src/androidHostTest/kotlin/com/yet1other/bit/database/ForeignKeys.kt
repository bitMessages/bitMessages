package com.yet1other.bit.database

import java.util.Properties

/** For a JDBC driver: foreign keys on, as in the app's drivers. */
internal fun foreignKeysOn() = Properties().apply { put("foreign_keys", "true") }
