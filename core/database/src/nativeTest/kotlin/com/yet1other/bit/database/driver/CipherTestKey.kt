package com.yet1other.bit.database.driver

/** A key of [first] and the bytes after it: another [first] is a wrong key. */
internal fun testKey(first: Int = 1) = DatabaseKey(ByteArray(DatabaseKey.SIZE) { (first + it).toByte() })
