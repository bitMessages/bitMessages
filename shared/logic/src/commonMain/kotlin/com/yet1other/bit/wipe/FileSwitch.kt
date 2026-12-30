package com.yet1other.bit.wipe

import com.yet1other.bit.common.di.CommonBindings
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.media.file.DefaultFileStore
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.FileStore
import kotlinx.coroutines.Dispatchers

/**
 * The files of the chats, as the emergency wipe reaches them from outside the graph (ADR-049 §4). Each graph is
 * [attach]ed when it is built: [wipe] must go through its own store, which ends every use of the files first, so
 * nothing writes one after. A resumed wipe at launch has no graph; a store over [disk] does then, without the vault and
 * the database. Main thread, but for [wipe].
 */
internal class FileSwitch(private val disk: FileDisk) {
    private var current: FileStore? = null

    fun attach(files: FileStore) {
        current = files
    }

    /** Deletes the files and the readable copies. Throws when something is left. */
    suspend fun wipe() = (current ?: ownStore()).wipe()

    private fun ownStore() =
        DefaultFileStore(disk, CommonBindings.provideRandomBytes(), SystemClocks.wall, Dispatchers.Default)
}
