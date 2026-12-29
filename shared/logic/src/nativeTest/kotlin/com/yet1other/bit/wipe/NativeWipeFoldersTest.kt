package com.yet1other.bit.wipe

import com.yet1other.bit.domain.audio.VoiceDrafts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The wipe empties the voice drafts that PR 11 keeps in Application Support, not the folder with the marker. */
class NativeWipeFoldersTest {

    @Test
    fun the_voice_drafts_are_in_the_wipe_and_application_support_itself_is_not() {
        val folders = NativePlatformWipe.wipeFolders(support = "/s", caches = "/c", temporary = "/t", library = "/l")

        assertTrue("/s/${VoiceDrafts.FOLDER}" in folders)
        assertFalse("/s" in folders)
        assertEquals(
            listOf("/s/media", "/s/partial", "/s/avatar", "/s/voice-drafts", "/s/files", "/c", "/t", "/l/Saved Application State"),
            folders,
        )
    }
}
