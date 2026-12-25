package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSMutableData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.dataWithLength
import platform.Foundation.writeToFile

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

    private fun copy(size: Long): FileCopy {
        assertTrue(NSMutableData.dataWithLength(size.toULong())!!.writeToFile(source, atomically = false))
        return runBlocking { UrlFile(NSURL.fileURLWithPath(source)).copyTo(target) }
    }

    @Test
    fun itIsCopiedUpToTheLimit() {
        assertEquals(FileCopy.Done("a map.pdf", FileLimits.MAX_BYTES), copy(FileLimits.MAX_BYTES))
        assertTrue(files.contentsEqualAtPath(source, andPath = target))
        assertEquals(FileCopy.TooLarge, copy(FileLimits.MAX_BYTES + 1))
        assertEquals(FileCopy.Done("a map.pdf", 0), copy(0))
        assertEquals(FileCopy.Done("a map.pdf", 3), copy(3))
        assertTrue(files.contentsEqualAtPath(source, andPath = target), "nothing of the one before is left")
    }

    @Test
    fun whatIsNotThereCannotBeRead() {
        assertEquals(FileCopy.Unreadable, runBlocking { UrlFile(NSURL.fileURLWithPath("$folder/gone")).copyTo(target) })
        assertEquals(FileCopy.Unreadable, runBlocking { UrlFile(NSURL.fileURLWithPath(folder)).copyTo(target) }, "a folder")
    }
}
