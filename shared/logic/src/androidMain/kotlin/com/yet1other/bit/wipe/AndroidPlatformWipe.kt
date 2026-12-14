package com.yet1other.bit.wipe

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ShortcutManager
import com.yet1other.bit.database.driver.deleteAndroidDatabase
import java.io.File
import java.io.IOException

internal class AndroidPlatformWipe(
    private val context: Context,
    private val stopMeshService: () -> Unit,
) : PlatformWipe {

    override fun stopService() = stopMeshService()

    override fun deleteDatabase() = deleteAndroidDatabase(context)

    override fun deleteFiles() {
        val left = (APP_FOLDERS.map { File(context.filesDir, it) } + context.cacheDir + context.codeCacheDir)
            .count { !emptyOrGone(it) }
        if (left > 0) throw IOException("$left folders not emptied")
    }

    override fun clearSystemTraces() {
        context.getSystemService(NotificationManager::class.java)?.cancelAll()
        context.getSystemService(ShortcutManager::class.java)?.removeAllDynamicShortcuts()
    }

    private companion object {
        /** Architecture §6.6, step 4: what the app keeps under filesDir (made by later milestones). */
        val APP_FOLDERS = listOf("media", "partial", "avatar")
    }
}

/** Removes what is inside [folder] (the folder itself may stay); true when nothing is left in it. */
internal fun emptyOrGone(folder: File): Boolean {
    if (!folder.exists()) return true
    folder.listFiles()?.forEach { it.deleteRecursively() }
    return folder.listFiles().isNullOrEmpty()
}
