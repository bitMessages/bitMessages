package com.yet1other.bit.feature.chat.photos

import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.feature.chat.share.CopyTimer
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

    private fun copies() = AndroidPhotoCopies(folder, SystemClocks.wall)

    @AfterTest
    fun tearDown() {
        cache.deleteRecursively()
    }

    @Test
    fun whatACrashLeftGoesAndTheRestOfTheCacheStays() {
        copies().newPath().let(::File).writeText("left")
        val other = File(cache, "other").also { it.writeText("o") }

        val copies = copies()
        copies.clean()

        assertEquals(0, folder.listFiles()?.size)
        assertTrue(other.exists())
    }

    @Test
    fun everyCopyHasItsOwnPathAlsoAfterTheSystemEmptiedTheCache() {
        val copies = copies()
        val first = File(copies.newPath()).also { it.writeText("1") }
        assertNotEquals(first.path, copies.newPath())
        copies.delete(first.path)
        assertFalse(first.exists())

        cache.deleteRecursively()
        File(copies.newPath()).writeText("2")
    }

    @Test
    fun aRecentPhotoOfTheCameraIsWaitedForAndGoesWhenNobodyCame() {
        val camera = File(folder, PhotoCopies.CAMERA).apply { mkdirs() }
        val taken = File(camera, "1.jpg").also { it.writeText("t") }
        val old =
            File(camera, "2.jpg").also {
                it.writeText("o")
                it.setLastModified(System.currentTimeMillis() - 2 * CopyTimer.LIFE_MS)
            }
        val copies = copies()
        copies.clean()
        assertTrue(taken.exists(), "the system may still give it to the chat")
        assertFalse(old.exists())

        val new = File(camera, "3.jpg").also { it.writeText("n") }
        copies.cleanTaken()
        assertFalse(taken.exists())
        assertTrue(new.exists(), "taken since the start")
    }
}
