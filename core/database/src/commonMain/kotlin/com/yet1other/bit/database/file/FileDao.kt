package com.yet1other.bit.database.file

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** The values of `file_message.state` (File.sq). */
object FileRowState {
    const val OFFERED = "OFFERED"
    const val WANTED = "WANTED"
    const val COMPLETE = "COMPLETE"
    const val CANCELLED = "CANCELLED"
    const val EXPIRED = "EXPIRED"
    const val BROKEN = "BROKEN"
}

/** The files of the chats: their rows (File.sq). The content is on disk, and a row names it. */
interface FileDao {
    /** The stored files that no row names any more, to be deleted from the disk; emits again after every change. */
    fun left(): Flow<List<String>>

    /** They are gone from the disk. */
    suspend fun forgetLeft(names: List<String>)

    /** Every stored file with a row, of the private chats and of Saved. */
    suspend fun storedNames(): Set<String>
}

@Inject
internal class DefaultFileDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : FileDao {

    private val files get() = database.fileQueries

    override fun left(): Flow<List<String>> = files.filesLeft().asFlow().mapToList(dispatchers.io).distinctUntilChanged()

    override suspend fun forgetLeft(names: List<String>) = withContext(dispatchers.io) {
        files.forgetLeft(names)
        Unit
    }

    override suspend fun storedNames(): Set<String> = withContext(dispatchers.io) { files.storedNames().awaitAsList().toSet() }
}
