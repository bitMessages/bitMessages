package com.yet1other.bit.wipe

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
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
}
