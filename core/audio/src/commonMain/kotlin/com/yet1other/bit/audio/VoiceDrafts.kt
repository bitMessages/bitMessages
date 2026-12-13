package com.yet1other.bit.audio

import com.yet1other.bit.common.state.RandomBytes

/**
 * Where a voice note lives until it is sent: one folder in app-private storage that is not backed up, file names
 * from [RandomBytes]. A note in this folder belongs to an open recorder only, so the first use in a process deletes
 * every file in it: those were left by a crash or a kill.
 */
class VoiceDrafts(private val folder: DraftFolder, private val random: RandomBytes) {
    private var cleaned = false

    /** A new path in the folder; the file does not exist yet. */
    fun newPath(): String {
        if (!cleaned) {
            cleaned = true
            folder.deleteAll()
        }
        val name = random.next(NAME_BYTES).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return folder.path(name + "." + VoiceFormat.EXTENSION)
    }

    fun delete(path: String) = folder.delete(path)

    private companion object {
        const val NAME_BYTES = 16
    }
}

/** The platform folder for [VoiceDrafts]. */
interface DraftFolder {
    /** The full path of [name] in the folder; creates the folder if needed. */
    fun path(name: String): String

    fun delete(path: String)

    fun deleteAll()
}
