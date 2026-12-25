package com.yet1other.bit.database

/** The most values one statement takes for an `IN ?`: SQLite before 3.32 (Android 10 and 11) binds no more. */
internal const val MAX_BOUND_IDS = 999
