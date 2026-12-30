package com.yet1other.bit.ui.common

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class UriPhotoTest {
    private val folder: File = Files.createTempDirectory("picked").toFile()
    private val target = File(folder, "1").path

    @AfterTest
    fun tearDown() {
        folder.deleteRecursively()
    }

    @Test
    fun itIsCopied() = runBlocking {
        assertTrue(UriPhoto { ByteArrayInputStream(byteArrayOf(1, 2)) }.copyTo(target))
        assertContentEquals(byteArrayOf(1, 2), File(target).readBytes())
    }

    @Test
    fun whateverTheOtherAppThrowsItCannotBeRead() = runBlocking {
        listOf(
                IllegalArgumentException("size"),
                SecurityException(),
                IllegalStateException(),
                NullPointerException(),
                FileNotFoundException(),
            )
            .forEach { failure -> assertFalse(UriPhoto { throw failure }.copyTo(target), "$failure") }
        assertFalse(UriPhoto { null }.copyTo(target))
    }

    @Test
    fun aCancelledCopyIsNotAPhotoThatCannotBeRead() {
        assertFailsWith<CancellationException> {
            runBlocking { UriPhoto { throw CancellationException() }.copyTo(target) }
        }
    }
}
