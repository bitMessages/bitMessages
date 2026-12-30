package com.yet1other.bit.audio

import android.content.Context
import com.yet1other.bit.domain.audio.VoiceDrafts
import dev.zacsweers.metro.Inject
import java.io.File

/** noBackupFilesDir/voice-drafts: app-private and never in a cloud or device-to-device backup. */
@Inject
internal class AndroidDraftFolder(context: Context) : DraftFolder {

    private val folder = File(context.noBackupFilesDir, VoiceDrafts.FOLDER)

    override fun path(name: String): String {
        folder.mkdirs()
        return File(folder, name).path
    }

    override fun delete(path: String) {
        File(path).delete()
    }

    override fun deleteAll() {
        folder.listFiles()?.forEach(File::delete)
    }
}
