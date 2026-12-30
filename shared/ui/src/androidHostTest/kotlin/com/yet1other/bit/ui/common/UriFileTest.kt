package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class UriFileTest {
    private val folder: File = Files.createTempDirectory("picked").toFile()
    private val target = File(folder, "1").path
    private val failures =
        listOf(
            IllegalArgumentException("size"),
            SecurityException(),
            IllegalStateException(),
            NullPointerException(),
            FileNotFoundException(),
        )

    @AfterTest
    fun tearDown() {
        folder.deleteRecursively()
    }

    private fun file(size: Int, name: () -> String? = { "a.pdf" }) =
        UriFile(name) { ByteArrayInputStream(ByteArray(size) { it.toByte() }) }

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
        val endless =
            object : InputStream() {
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
        assertFailsWith<CancellationException> {
            runBlocking { UriFile({ "a" }) { throw CancellationException() }.copyTo(target) }
        }
    }

    /** A document with [content]; null once it is deleted. Opening it truncates it. */
    private inner class Document(var content: String?) {
        fun place(open: (ByteArrayOutputStream) -> OutputStream? = { it }, empty: () -> Boolean = { content == "" }) =
            UriPlace(
                open = {
                    val written =
                        object : ByteArrayOutputStream() {
                            override fun close() {
                                content = toString()
                            }
                        }
                    open(written)?.also { content = "" }
                },
                empty = empty,
                delete = { content = null },
            )
    }

    private val whole: suspend () -> String? = { target.also { File(it).writeText("map") } }

    @Test
    fun aFileIsSavedWholeAlsoOverOneThatWasThere() = runBlocking {
        for (before in listOf("", "the user's own file")) {
            val document = Document(before)
            assertTrue(document.place().save(whole))
            assertEquals("map", document.content)
        }
    }

    @Test
    fun withoutACopyTheNewDocumentGoesAndAFileThatWasThereStays() = runBlocking {
        for (copy in listOf<suspend () -> String?>({ null }, { File(folder, "gone").path })) {
            val (new, own) = Document("") to Document("own")
            assertFalse(new.place().save(copy))
            assertNull(new.content)
            assertFalse(own.place().save(copy))
            assertEquals("own", own.content)
        }
    }

    @Test
    fun aDocumentThatDoesNotOpenIsDeletedOnlyWhenItIsEmpty() = runBlocking {
        for (open in
            listOf<(OutputStream) -> OutputStream?>({ null }) +
                failures.map { failure -> { _: OutputStream -> throw failure } }) {
            val (new, own) = Document("") to Document("own")
            assertFalse(new.place(open).save(whole))
            assertNull(new.content)
            assertFalse(own.place(open).save(whole))
            assertEquals("own", own.content)
        }
    }

    @Test
    fun aDocumentOfAnUnknownSizeStays() = runBlocking {
        for (failure in failures) {
            val document = Document("")
            assertFalse(document.place(empty = { throw failure }).save { null })
            assertEquals("", document.content)
        }
    }

    @Test
    fun aDocumentWrittenInPartGoes() = runBlocking {
        for (failure in failures) {
            val document = Document("own")
            val place =
                document.place(
                    open = { written ->
                        object : OutputStream() {
                            override fun write(byte: Int) = throw failure

                            override fun write(bytes: ByteArray, from: Int, size: Int) {
                                written.write(bytes, from, 1)
                                throw failure
                            }

                            override fun close() = written.close()
                        }
                    },
                )
            assertFalse(place.save(whole))
            assertNull(document.content, "$failure")
        }
    }

    @Test
    fun aDeleteThatFailsIsNoCrash() = runBlocking {
        for (failure in failures) assertFalse(
            UriPlace(open = { null }, empty = { true }, delete = { throw failure }).save(whole),
        )
    }
}
