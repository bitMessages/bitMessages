package com.yet1other.bit.data.storage

import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseHeader
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore

/**
 * The launch table of ADR-006 §4. A key is made in one case only, when there is no file: a new key over a file that is
 * there would lose it. What may pass is [DatabaseOpening.TryAgain], and only proof makes a file unreadable, since the
 * user is then offered to erase it.
 */
suspend fun openDatabase(
    file: DatabaseFile,
    keys: DatabaseKeyStore,
    supported: Long = AppDatabase.Schema.version,
): DatabaseOpening =
    when (file.header()) {
        DatabaseHeader.MISSING ->
            when (val key = keys.readOrMake()) {
                is DatabaseKeyState.Present -> DatabaseOpening.Ready(DatabaseKey(key.key))
                else -> DatabaseOpening.TryAgain
            }
        DatabaseHeader.PLAINTEXT -> DatabaseOpening.Unreadable(Reason.PLAINTEXT)
        DatabaseHeader.REFUSED -> DatabaseOpening.TryAgain
        DatabaseHeader.ENCRYPTED ->
            when (val key = keys.read()) {
                is DatabaseKeyState.Present -> withKey(file, DatabaseKey(key.key), supported)
                DatabaseKeyState.Absent -> DatabaseOpening.Unreadable(Reason.NO_KEY)
                DatabaseKeyState.Damaged -> DatabaseOpening.Unreadable(Reason.DAMAGED_KEY)
                DatabaseKeyState.Unavailable -> DatabaseOpening.TryAgain
            }
    }

private fun withKey(file: DatabaseFile, key: DatabaseKey, supported: Long): DatabaseOpening =
    when (val stored = file.version(key)) {
        is StoredVersion.Found ->
            if (stored.version > supported) DatabaseOpening.Newer(stored.version, supported)
            else DatabaseOpening.Ready(key)
        StoredVersion.LeftToDriver -> DatabaseOpening.Ready(key)
        StoredVersion.Unreadable -> DatabaseOpening.Unreadable(Reason.WRONG_KEY_OR_DAMAGED_FILE)
        StoredVersion.Refused -> DatabaseOpening.TryAgain
    }
