package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.VoiceDrafts
import dev.zacsweers.metro.Inject
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

/** Application Support/voice-drafts, marked as excluded from iCloud and computer backups. */
@OptIn(ExperimentalForeignApi::class)
@Inject
internal class NativeDraftFolder : DraftFolder {

    private val folder: String by lazy {
        val support =
            NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
        "$support/${VoiceDrafts.FOLDER}"
    }

    override fun path(name: String): String {
        val files = NSFileManager.defaultManager
        if (!files.fileExistsAtPath(folder)) {
            files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
            NSURL.fileURLWithPath(folder, isDirectory = true)
                .setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
        }
        return "$folder/$name"
    }

    override fun delete(path: String) {
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }

    override fun deleteAll() {
        val files = NSFileManager.defaultManager
        files.contentsOfDirectoryAtPath(folder, error = null)?.forEach { name ->
            files.removeItemAtPath("$folder/$name", error = null)
        }
    }
}
