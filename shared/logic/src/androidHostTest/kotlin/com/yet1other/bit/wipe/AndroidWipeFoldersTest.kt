package com.yet1other.bit.wipe

import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The wipe empties the voice drafts that PR 11 keeps in noBackupFilesDir, and leaves the marker beside them. */
class AndroidWipeFoldersTest {

    private val root: File = Files.createTempDirectory("wipe-folders").toFile()
    private val files = File(root, "files")
    private val noBackup = File(root, "no_backup")
    private val cache = File(root, "cache")
    private val codeCache = File(root, "code_cache")

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun the_voice_drafts_and_the_app_folders_are_emptied_and_the_marker_stays() {
        val draft =
            File(noBackup, "${VoiceDrafts.FOLDER}/draft-1.wav").also {
                it.parentFile.mkdirs()
                it.writeText("a")
            }
        val marker = File(noBackup, "wipe.marker").also { it.writeText("1") }
        val file =
            File(noBackup, "files/0a").also {
                it.parentFile.mkdirs()
                it.writeText("f")
            }
        val media =
            File(files, "media/photo.jpg").also {
                it.parentFile.mkdirs()
                it.writeText("b")
            }
        val picked =
            File(cache, "${PhotoCopies.FOLDER}/1").also {
                it.parentFile.mkdirs()
                it.writeText("d")
            }
        val shared =
            File(cache, "${PhotoExport.FOLDER}/photo-1.jpg").also {
                it.parentFile.mkdirs()
                it.writeText("e")
            }
        val cached =
            File(cache, "c/d.bin").also {
                it.parentFile.mkdirs()
                it.writeText("c")
            }

        val left = androidWipeFolders(files, noBackup, cache, codeCache).count { !emptyOrGone(it) }

        assertEquals(0, left)
        listOf(draft, file, media, cached, picked, shared).forEach { assertTrue(!it.exists(), it.name) }
        assertTrue(marker.exists())
    }
}
