package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class UriFileTest {
    private val folder: File = Files.createTempDirectory("picked").toFile()
    private val target = File(folder, "1").path
    private val failures =
        listOf(IllegalArgumentException("size"), SecurityException(), IllegalStateException(), NullPointerException(), FileNotFoundException())

    @AfterTest
    fun tearDown() {
        folder.deleteRecursively()
    }

    private fun file(size: Int, name: () -> String? = { "a.pdf" }) = UriFile(name) { ByteArrayInputStream(ByteArray(size) { it.toByte() }) }

    @Test
    fun itIsCopiedUpToTheLimit() = runBlocking {
        val most = FileLimits.MAX_BYTES.toInt()
        assertEquals(FileCopy.Done("a.pdf", FileLimits.MAX_BYTES), file(most).copyTo(target))
        assertContentEquals(ByteArray(most) { it.toByte() }, File(target).readBytes())
        assertEquals(FileCopy.TooLarge, file(most + 1).copyTo(target))
        assertEquals(FileCopy.Done("a.pdf", 0), file(0).copyTo(target))
    }

    @Test
    fun aFileWithoutAnEndIsNotReadToIt() = runBlocking {
        var given = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 0
            override fun read(bytes: ByteArray, from: Int, size: Int): Int = size.also { given += it }
        }
        assertEquals(FileCopy.TooLarge, UriFile({ "a" }) { endless }.copyTo(target))
        assertTrue(given < FileLimits.MAX_BYTES + 64 * 1024 && File(target).length() <= FileLimits.MAX_BYTES)
    }

    @Test
    fun whateverTheOtherAppThrowsItCannotBeReadOrHasNoName() = runBlocking {
        for (failure in failures) {
            assertEquals(FileCopy.Unreadable, UriFile({ "a" }) { throw failure }.copyTo(target), "$failure")
            assertEquals(FileCopy.Done(null, 3), file(3) { throw failure }.copyTo(target), "$failure")
        }
        assertEquals(FileCopy.Unreadable, UriFile({ "a" }) { null }.copyTo(target))
    }

    @Test
    fun aCancelledCopyGoesOnAsCancelled() {
        assertFailsWith<CancellationException> { runBlocking { UriFile({ "a" }) { throw CancellationException() }.copyTo(target) } }
    }

    @Test
    fun aFileIsSavedWholeOrTheNewDocumentIsDeleted() = runBlocking {
        File(target).writeText("map")
        var deleted = 0
        val out = ByteArrayOutputStream()
        assertTrue(UriPlace({ out }) { deleted++ }.save { target })
        assertEquals("map", out.toString())
        assertEquals(0, deleted)

        assertFalse(UriPlace({ out }) { deleted++ }.save { null })
        assertFalse(UriPlace({ out }) { deleted++ }.save { File(folder, "gone").path })
        assertFalse(UriPlace({ null }) { deleted++ }.save { target })
        for (failure in failures) assertFalse(UriPlace({ throw failure }) { deleted++; throw failure }.save { target })
        assertEquals(3 + failures.size, deleted)
    }
}
