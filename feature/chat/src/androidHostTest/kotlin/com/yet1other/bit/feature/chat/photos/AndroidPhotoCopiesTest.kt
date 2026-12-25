package com.yet1other.bit.feature.chat.photos

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AndroidPhotoCopiesTest {
    private val cache: File = Files.createTempDirectory("cache").toFile()
    private val folder = File(cache, PhotoCopies.FOLDER)

    @AfterTest
    fun tearDown() {
        cache.deleteRecursively()
    }

    @Test
    fun whatACrashLeftGoesAndTheRestOfTheCacheStays() {
        AndroidPhotoCopies(folder).newPath().let(::File).writeText("left")
        val other = File(cache, "other").also { it.writeText("o") }

        val copies = AndroidPhotoCopies(folder)
        copies.clean()

        assertEquals(0, folder.listFiles()?.size)
        assertTrue(other.exists())
    }

    @Test
    fun everyCopyHasItsOwnPathAlsoAfterTheSystemEmptiedTheCache() {
        val copies = AndroidPhotoCopies(folder)
        val first = File(copies.newPath()).also { it.writeText("1") }
        assertNotEquals(first.path, copies.newPath())
        copies.delete(first.path)
        assertFalse(first.exists())

        cache.deleteRecursively()
        File(copies.newPath()).writeText("2")
    }
}
