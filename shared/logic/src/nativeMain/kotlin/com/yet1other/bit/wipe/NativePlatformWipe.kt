package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.deleteNativeDatabase
import com.yet1other.bit.database.driver.nativeDatabaseExists
import com.yet1other.bit.database.driver.nativeDatabaseFile
import com.yet1other.bit.database.driver.nativeSavedToKeep
import com.yet1other.bit.domain.audio.VoiceDrafts
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLibraryDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDomainMask
import platform.UserNotifications.UNUserNotificationCenter

@OptIn(ExperimentalForeignApi::class)
internal class NativePlatformWipe : PlatformWipe {

    /** No foreground service on Apple platforms; the radio switch already stopped the radio. */
    override fun stopService() = Unit

    override fun databaseExists() = nativeDatabaseExists()

    override val databaseFile = nativeDatabaseFile()

    override suspend fun savedToKeep(key: DatabaseKey) = nativeSavedToKeep(key)

    override fun deleteDatabase() = deleteNativeDatabase()

    override fun deleteFiles() {
        val folders =
            wipeFolders(
                support = directory(NSApplicationSupportDirectory),
                caches = directory(NSCachesDirectory),
                temporary = NSTemporaryDirectory().trimEnd('/'),
            )
        // Before the check, so a folder that stays does not save it.
        eraseSavedScreens(directory(NSLibraryDirectory))
        val left = folders.count { !emptyOrGone(it) }
        check(left == 0) { "$left folders not emptied" }
    }

    /**
     * What iOS saved of the screens: a launch that finishes a wipe does not restore it, but the one after it would,
     * with the chats of the old identity in it. The folder is the system's. If it refuses, no try would ever help and
     * the wipe would never finish, so that is only logged.
     */
    internal fun eraseSavedScreens(library: String) {
        if (!emptyOrGone("$library/Saved Application State")) Log.w(TAG, "the saved state of the screens is not erased")
    }

    override suspend fun clearSystemTraces() {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllDeliveredNotifications()
        center.removeAllPendingNotificationRequests()
    }

    private fun emptyOrGone(folder: String): Boolean {
        val files = NSFileManager.defaultManager
        if (!files.fileExistsAtPath(folder)) return true
        files.contentsOfDirectoryAtPath(folder, null)?.forEach { files.removeItemAtPath("$folder/$it", null) }
        return files.contentsOfDirectoryAtPath(folder, null).isNullOrEmpty()
    }

    companion object {
        private const val TAG = "Wipe"

        /**
         * Architecture §6.6, step 4: what the app keeps under Application Support (media, partial and avatar from later
         * milestones; [VoiceDrafts.FOLDER], the folder core:audio writes the drafts to, ADR-040; the files of the
         * chats, ADR-049, gone before the database already), the caches and the temporary folder. Not Application
         * Support itself: it holds the database's folder and the wipe marker.
         */
        internal fun wipeFolders(support: String, caches: String, temporary: String): List<String> =
            listOf("media", "partial", "avatar", VoiceDrafts.FOLDER, "files").map { "$support/$it" } +
                caches +
                temporary

        fun directory(kind: ULong): String =
            NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String

        /** Beside the database's folder, outside anything the wipe deletes. */
        fun markerPath(): String = "${directory(NSApplicationSupportDirectory)}/wipe.marker"
    }
}
