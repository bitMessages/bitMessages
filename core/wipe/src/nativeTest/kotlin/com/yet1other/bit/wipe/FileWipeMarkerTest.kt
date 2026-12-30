package com.yet1other.bit.wipe

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.chmod

@OptIn(ExperimentalForeignApi::class)
class FileWipeMarkerTest {

    private val dir = NSTemporaryDirectory().trimEnd('/') + "/wipe-" + NSUUID().UUIDString

    @BeforeTest
    fun setUp() {
        assertTrue(NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null))
    }

    @AfterTest
    fun tearDown() {
        chmod(dir, ALL.toUShort())
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    @Test
    fun writeCreatesTheFolderAndTheMarkerAndDeleteRemovesIt() {
        val marker = fileWipeMarker("$dir/support/wipe.marker")

        assertFalse(marker.exists())
        marker.write()
        // A resumed wipe writes it again.
        marker.write()
        assertTrue(marker.exists())
        marker.delete()
        assertFalse(marker.exists())
        marker.delete()
    }

    @Test
    fun itKeepsWhatAnEarlierWipeLeftForTheNextProcess() {
        val path = "$dir/wipe.marker"
        assertNull(fileWipeMarker(path).earlierLeft())
        for (left in listOf(true, false, true)) {
            fileWipeMarker(path).write(earlierLeft = left)
            assertEquals(left, fileWipeMarker(path).earlierLeft())
        }
        // One that a kill cut off.
        assertTrue(NSFileManager.defaultManager.createFileAtPath(path, null, null))
        assertTrue(fileWipeMarker(path).exists())
        assertNull(fileWipeMarker(path).earlierLeft())
    }

    /** Files can be made in it, but it cannot be opened, so it cannot be synced: the wipe must go on. */
    @Test
    fun aFolderThatCannotBeOpenedDoesNotStopTheWipe() {
        assertEquals(0, chmod(dir, NO_READ.toUShort()))
        val marker = fileWipeMarker("$dir/wipe.marker")

        marker.write()
        assertTrue(marker.exists())
        marker.delete()
        assertFalse(marker.exists())
    }

    private companion object {
        /** 0700 and 0300. */
        const val ALL = 448
        const val NO_READ = 192
    }
}
