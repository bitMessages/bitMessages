package com.yet1other.bit.wipe

import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileWipeMarkerTest {

    @Test
    fun write_creates_the_folder_and_the_marker_and_delete_removes_it() {
        val dir = Files.createTempDirectory("wipe").toFile()
        val marker = fileWipeMarker(dir.resolve("support/wipe.marker").path)

        assertFalse(marker.exists())
        marker.write()
        assertTrue(marker.exists())
        marker.delete()
        assertFalse(marker.exists())
        // Twice is fine: the wipe deletes the marker again after a crash between the two.
        marker.delete()
        dir.deleteRecursively()
    }

    @Test
    fun it_keeps_what_an_earlier_wipe_left_for_the_next_process() {
        val file = Files.createTempDirectory("wipe").toFile().resolve("wipe.marker")
        assertNull(fileWipeMarker(file.path).earlierLeft())
        for (left in listOf(true, false, true)) {
            fileWipeMarker(file.path).write(earlierLeft = left)
            assertEquals(left, fileWipeMarker(file.path).earlierLeft())
            assertEquals(1, file.length())
        }
        // As the versions before wrote it, and one that a kill cut off.
        file.writeBytes(byteArrayOf(1))
        assertEquals(false, fileWipeMarker(file.path).earlierLeft())
        file.writeBytes(ByteArray(0))
        assertTrue(fileWipeMarker(file.path).exists())
        assertNull(fileWipeMarker(file.path).earlierLeft())
        file.parentFile!!.deleteRecursively()
    }

    @Test
    fun a_folder_that_cannot_be_made_fails_the_marker_by_name() {
        val dir = Files.createTempDirectory("wipe").toFile()
        dir.resolve("support").writeText("a file in the folder's place")

        val failure = assertFailsWith<IOException> { fileWipeMarker(dir.resolve("support/wipe.marker").path).write() }
        assertEquals("wipe marker folder not created", failure.message)
        dir.deleteRecursively()
    }

    /** Files can be made in it, but it cannot be opened, so it cannot be synced: the wipe must go on. */
    @Test
    fun a_folder_that_cannot_be_opened_does_not_stop_the_wipe() {
        val dir = Files.createTempDirectory("wipe").toFile()
        val marker = fileWipeMarker(dir.resolve("wipe.marker").path)
        try {
            assertTrue(dir.setReadable(false))
            marker.write()
            assertTrue(marker.exists())
            marker.delete()
            assertFalse(marker.exists())
        } finally {
            dir.setReadable(true)
            dir.deleteRecursively()
        }
    }
}
