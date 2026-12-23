package com.yet1other.bit.wipe

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.chmod
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
