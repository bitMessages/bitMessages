package com.yet1other.bit.domain.audio

/**
 * Where a voice note lives until it is sent: one folder in app-private storage that is not backed up. A note in it
 * belongs to an open recorder only; whatever is still there when the app starts was left by a crash or a kill.
 */
interface VoiceDrafts {
    /** A new path in the folder; the file does not exist yet. */
    fun newPath(): String

    fun delete(path: String)

    /** Deletes every draft in the folder. */
    fun clean()

    companion object {
        /**
         * The drafts folder's name, inside noBackupFilesDir on Android and Application Support on Apple platforms. One
         * name for core:audio, which writes the drafts, and for the emergency wipe, which empties the folder, so a
         * rename on one side cannot make the wipe miss them.
         */
        const val FOLDER = "voice-drafts"
    }
}
