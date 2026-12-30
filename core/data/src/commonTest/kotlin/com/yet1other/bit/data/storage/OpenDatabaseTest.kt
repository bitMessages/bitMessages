package com.yet1other.bit.data.storage

import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseHeader
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.fail
import kotlinx.coroutines.test.runTest

/** The launch table of ADR-006 §4, row by row. */
class OpenDatabaseTest {

    private var made = 0
    private var asked = 0

    private suspend fun open(
        header: DatabaseHeader,
        key: DatabaseKeyState,
        version: StoredVersion? = null,
    ): DatabaseOpening =
        openDatabase(
            file =
                object : DatabaseFile {
                    override fun header() = header

                    override fun version(key: DatabaseKey): StoredVersion {
                        asked++
                        return version ?: fail("the file must not be opened")
                    }
                },
            keys =
                object : DatabaseKeyStore {
                    override suspend fun read() = key

                    override suspend fun readOrMake(): DatabaseKeyState {
                        if (key is DatabaseKeyState.Present || key == DatabaseKeyState.Unavailable) return key
                        made++
                        return present
                    }

                    override suspend fun erase() = fail("a launch erases nothing")
                },
            supported = 3,
        )

    @Test
    fun withoutAFileTheStoredKeyIsTakenOrANewOneIsMade() = runTest {
        assertIs<DatabaseOpening.Ready>(open(DatabaseHeader.MISSING, present))
        assertEquals(0, made)
        assertIs<DatabaseOpening.Ready>(open(DatabaseHeader.MISSING, DatabaseKeyState.Absent))
        assertIs<DatabaseOpening.Ready>(open(DatabaseHeader.MISSING, DatabaseKeyState.Damaged))
        assertEquals(2, made)
    }

    @Test
    fun withoutAFileAndWithAStoreThatRefusesNothingIsMade() = runTest {
        assertEquals(DatabaseOpening.TryAgain, open(DatabaseHeader.MISSING, DatabaseKeyState.Unavailable))
        assertEquals(0, made)
    }

    /** The rule that matters most: with a new key the file would be lost, also to a key store that comes back. */
    @Test
    fun overAFileThatIsThereNoKeyIsEverMade() = runTest {
        for (header in DatabaseHeader.entries - DatabaseHeader.MISSING) {
            for (key in
                listOf(DatabaseKeyState.Absent, DatabaseKeyState.Unavailable, DatabaseKeyState.Damaged, present)) {
                open(header, key, StoredVersion.Unreadable)
            }
        }
        assertEquals(0, made)
    }

    @Test
    fun anEncryptedFileOpensWithItsKeyUnlessItIsNewer() = runTest {
        assertIs<DatabaseOpening.Ready>(open(DatabaseHeader.ENCRYPTED, present, StoredVersion.Found(3)))
        assertIs<DatabaseOpening.Ready>(
            open(DatabaseHeader.ENCRYPTED, present, StoredVersion.Found(2)),
            "the driver migrates it",
        )
        assertIs<DatabaseOpening.Ready>(open(DatabaseHeader.ENCRYPTED, present, StoredVersion.LeftToDriver))
        assertEquals(
            DatabaseOpening.Newer(stored = 4, supported = 3),
            open(DatabaseHeader.ENCRYPTED, present, StoredVersion.Found(4)),
        )
    }

    @Test
    fun whatMayPassIsTriedAgain() = runTest {
        assertEquals(DatabaseOpening.TryAgain, open(DatabaseHeader.ENCRYPTED, DatabaseKeyState.Unavailable))
        assertEquals(DatabaseOpening.TryAgain, open(DatabaseHeader.REFUSED, present))
        assertEquals(0, asked)
        assertEquals(DatabaseOpening.TryAgain, open(DatabaseHeader.ENCRYPTED, present, StoredVersion.Refused))
    }

    @Test
    fun aFileThatNobodyCanReadSaysWhy() = runTest {
        assertEquals(DatabaseOpening.Unreadable(Reason.NO_KEY), open(DatabaseHeader.ENCRYPTED, DatabaseKeyState.Absent))
        assertEquals(
            DatabaseOpening.Unreadable(Reason.DAMAGED_KEY),
            open(DatabaseHeader.ENCRYPTED, DatabaseKeyState.Damaged),
        )
        assertEquals(DatabaseOpening.Unreadable(Reason.PLAINTEXT), open(DatabaseHeader.PLAINTEXT, present))
        assertEquals(0, asked)
        assertEquals(
            DatabaseOpening.Unreadable(Reason.WRONG_KEY_OR_DAMAGED_FILE),
            open(DatabaseHeader.ENCRYPTED, present, StoredVersion.Unreadable),
        )
    }

    private companion object {
        val present = DatabaseKeyState.Present(ByteArray(DatabaseKey.SIZE) { 7 })
    }
}
