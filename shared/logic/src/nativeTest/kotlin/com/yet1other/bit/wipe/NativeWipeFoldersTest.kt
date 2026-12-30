package com.yet1other.bit.wipe

import com.yet1other.bit.domain.audio.VoiceDrafts
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.chmod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The wipe empties the voice drafts that PR 11 keeps in Application Support, not the folder with the marker. */
@OptIn(ExperimentalForeignApi::class)
class NativeWipeFoldersTest {

    @Test
    fun the_voice_drafts_are_in_the_wipe_and_application_support_itself_is_not() {
        val folders = NativePlatformWipe.wipeFolders(support = "/s", caches = "/c", temporary = "/t")

        assertTrue("/s/${VoiceDrafts.FOLDER}" in folders)
        assertFalse("/s" in folders)
        assertEquals(
            listOf("/s/media", "/s/partial", "/s/avatar", "/s/voice-drafts", "/s/files", "/c", "/t"),
            folders,
        )
    }

    /** The folder is the system's: one that it does not give up must not keep every wipe from its end. */
    @Test
    fun the_saved_screens_go_and_a_refusal_does_not_fail_the_step() {
        val files = NSFileManager.defaultManager
        val library = NSTemporaryDirectory().trimEnd('/') + "/wipe-" + NSUUID().UUIDString
        val state = "$library/Saved Application State"
        assertTrue(files.createDirectoryAtPath("$state/app.savedState", true, null, null))
        val wipe = NativePlatformWipe()
        try {
            // 0500, and 0700 after it.
            assertEquals(0, chmod(state, 0x140u))
            wipe.eraseSavedScreens(library)
            assertEquals(1, files.contentsOfDirectoryAtPath(state, null)?.size)

            assertEquals(0, chmod(state, 0x1C0u))
            wipe.eraseSavedScreens(library)
            assertEquals(0, files.contentsOfDirectoryAtPath(state, null)?.size)
        } finally {
            chmod(state, 0x1C0u)
            files.removeItemAtPath(library, null)
        }
        wipe.eraseSavedScreens(library)
    }
}
