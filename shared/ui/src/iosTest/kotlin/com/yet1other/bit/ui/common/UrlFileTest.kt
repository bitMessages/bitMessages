package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.file.FileLimits
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSMutableData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dataWithLength
import platform.Foundation.writeToFile

/**
 * The copy alone: the file coordinator does not answer in the simulator of the tests, which runs without its services.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class UrlFileTest {
    private val files = NSFileManager.defaultManager
    private val folder = NSTemporaryDirectory() + NSUUID().UUIDString
    private val source = "$folder/a map.pdf"
    private val target = "$folder/1"

    @BeforeTest
    fun setUp() {
        files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, error = null)
    }

    private fun copy(size: Long): Long? {
        assertTrue(NSMutableData.dataWithLength(size.toULong())!!.writeToFile(source, atomically = false))
        return copyAtMost(source, target, FileLimits.MAX_BYTES)
    }

    @Test
    fun itIsCopiedUpToTheLimit() {
        assertEquals(FileLimits.MAX_BYTES, copy(FileLimits.MAX_BYTES))
        assertTrue(files.contentsEqualAtPath(source, andPath = target))
        assertTrue(copy(FileLimits.MAX_BYTES + 1)!! > FileLimits.MAX_BYTES)
        assertEquals(0, copy(0))
        assertEquals(3, copy(3))
        assertTrue(files.contentsEqualAtPath(source, andPath = target), "nothing of the one before is left")
    }

    @Test
    fun whatIsNotThereCannotBeRead() {
        assertNull(copyAtMost("$folder/gone", target, FileLimits.MAX_BYTES))
        assertNull(copyAtMost(folder, target, FileLimits.MAX_BYTES), "a folder")
    }
}
