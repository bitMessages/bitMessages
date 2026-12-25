package com.yet1other.bit.feature.chat.photos

import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.feature.chat.share.CopyTimer
import java.io.File

/** [PhotoCopies] in [folder]. */
internal class AndroidPhotoCopies(private val folder: File, private val wall: WallClock) : PhotoCopies {
    private var last = 0
    private val camera = File(folder, PhotoCopies.CAMERA)
    private var waiting = emptyList<File>()

    override fun newPath(): String {
        folder.mkdirs()
        return File(folder, "${++last}").path
    }

    override fun delete(path: String) {
        File(path).delete()
    }

    override fun clean() {
        val recent = wall.nowEpochMs() - CopyTimer.LIFE_MS
        waiting = camera.listFiles()?.filter { it.lastModified() >= recent }.orEmpty()
        folder.listFiles()?.filter { it != camera }?.forEach { it.deleteRecursively() }
        camera.listFiles()?.filter { it !in waiting }?.forEach { it.delete() }
    }

    override fun cleanTaken() {
        waiting.forEach { it.delete() }
        waiting = emptyList()
    }
}
