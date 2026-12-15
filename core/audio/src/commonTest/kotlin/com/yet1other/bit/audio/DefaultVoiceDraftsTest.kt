package com.yet1other.bit.audio

import com.yet1other.bit.common.state.RandomBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DefaultVoiceDraftsTest {

    private val folder = FakeFolder()
    private var counter = 0
    private val drafts = DefaultVoiceDrafts(folder, RandomBytes { size -> ByteArray(size) { (counter++).toByte() } })

    @Test
    fun a_path_is_random_hex_with_the_voice_extension() {
        val first = drafts.newPath()
        val second = drafts.newPath()

        assertEquals("000102030405060708090a0b0c0d0e0f.m4a", first)
        assertNotEquals(first, second)
    }

    @Test
    fun files_left_by_a_crash_go_at_the_first_recording() {
        folder.files += "left-by-crash.m4a"

        drafts.newPath()

        assertFalse("left-by-crash.m4a" in folder.files)
    }

    @Test
    fun clean_deletes_every_draft_and_the_next_path_keeps_the_files_after_it() {
        folder.files += "left-by-crash.m4a"

        drafts.clean()
        assertTrue(folder.files.isEmpty())

        folder.files += "being-recorded.m4a"
        drafts.newPath()
        assertEquals(setOf("being-recorded.m4a"), folder.files)
    }

    private class FakeFolder : DraftFolder {
        val files = mutableSetOf<String>()

        override fun path(name: String): String = name

        override fun delete(path: String) {
            files -= path
        }

        override fun deleteAll() = files.clear()
    }
}
