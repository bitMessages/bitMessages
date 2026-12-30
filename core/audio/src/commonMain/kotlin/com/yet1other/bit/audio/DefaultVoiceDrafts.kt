package com.yet1other.bit.audio

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceFormat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/** [VoiceDrafts] in a platform [DraftFolder], file names from [RandomBytes]. */
@SingleIn(AppScope::class)
@Inject
class DefaultVoiceDrafts(private val folder: DraftFolder, private val random: RandomBytes) : VoiceDrafts {
    private var cleaned = false

    override fun newPath(): String {
        if (!cleaned) clean()
        val name = random.next(NAME_BYTES).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return folder.path(name + "." + VoiceFormat.EXTENSION)
    }

    override fun delete(path: String) = folder.delete(path)

    override fun clean() {
        cleaned = true
        folder.deleteAll()
    }

    private companion object {
        const val NAME_BYTES = 16
    }
}

/** The platform folder for [DefaultVoiceDrafts]. */
interface DraftFolder {
    /** The full path of [name] in the folder; creates the folder if needed. */
    fun path(name: String): String

    fun delete(path: String)

    fun deleteAll()
}
