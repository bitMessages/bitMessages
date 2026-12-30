package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.NSFileImmutable
import platform.Foundation.NSFileManager
import platform.Foundation.NSFilePosixPermissions
import platform.Foundation.NSFileSystemFileNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dataWithContentsOfFile

/**
 * A database that iOS keeps closed against one that cannot be opened for another reason. The simulator has no data
 * protection, so an immutable file stands in: it answers an open for writing with the same EPERM.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseLockTest {

    private val files = NSFileManager.defaultManager
    private val dir = NSTemporaryDirectory() + "database-lock-" + NSUUID().UUIDString
    private val path = "$dir/$DATABASE_NAME"

    init {
        files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest
    fun tearDown() {
        refuse(false)
        files.removeItemAtPath(dir, error = null)
    }

    private fun refuse(on: Boolean) {
        files.setAttributes(mapOf<Any?, Any?>(NSFileImmutable to on), ofItemAtPath = path, error = null)
    }

    private fun databaseWithAChat() {
        val driver = nativeDriver(dir, testKey())
        driver.execute(null, "INSERT INTO peer(peer_id, last_seen) VALUES (x'0102030405060708', 42)", 0)
        driver.execute(
            null,
            "INSERT INTO chat(kind, peer_id, last_activity) VALUES ('PRIVATE', x'0102030405060708', 3)",
            0,
        )
        driver.close()
    }

    private fun lastActivity(): Long? {
        val driver = nativeDriver(dir, testKey())
        return driver
            .executeQuery(
                null,
                "SELECT last_activity FROM chat WHERE peer_id = x'0102030405060708'",
                { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
                0,
            )
            .value
            .also { driver.close() }
    }

    private fun fileNumber() = files.attributesOfItemAtPath(path, error = null)?.get(NSFileSystemFileNumber)

    @Test
    fun aLockedDatabaseIsLeftAloneAndIsTheSameAfterTheUnlock() {
        databaseWithAChat()
        val number = assertNotNull(fileNumber())
        val before = assertNotNull(NSData.dataWithContentsOfFile(path))

        refuse(true)
        assertTrue(databaseLocked(path) { false })
        assertEquals(number, fileNumber(), "the same file")
        assertEquals(before, NSData.dataWithContentsOfFile(path), "byte for byte the same")

        refuse(false)
        assertFalse(databaseLocked(path) { true })
        assertEquals(3L, lastActivity())
        assertEquals(number, fileNumber(), "the same file after the app opened it")
    }

    /** The usual state of a phone in a pocket: iOS says "not available", but the database opens. */
    @Test
    fun aPhoneThatIsLockedAfterItsFirstUnlockHasNoLockedDatabase() {
        databaseWithAChat()

        assertFalse(databaseLocked(path) { false })
    }

    @Test
    fun aRefusedFileOnAnUnlockedPhoneIsARealError() {
        databaseWithAChat()
        refuse(true)

        assertFalse(databaseLocked(path) { true })
    }

    @Test
    fun aFileWithoutPermissionsIsARealErrorEvenWhileThePhoneIsLocked() {
        databaseWithAChat()
        files.setAttributes(mapOf<Any?, Any?>(NSFilePosixPermissions to 0), ofItemAtPath = path, error = null)

        assertFalse(databaseLocked(path) { fail("the file already said why") })
    }

    /** A first launch before the unlock could not make the database: it waits too, and makes no file by asking. */
    @Test
    fun aMissingDatabaseWaitsForTheUnlockAndIsNotMade() {
        assertTrue(databaseLocked(path) { false })
        assertFalse(databaseLocked(path) { true })
        assertFalse(files.fileExistsAtPath(path))
    }
}
