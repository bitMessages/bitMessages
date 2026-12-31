package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [clear] takes what is clearable of a kind, as the real one does. */
internal class FakeStorage(vararg kinds: Pair<StoredKind, StoredAmount>) : StorageRepository {
    var usage = StorageUsage(mapOf(*kinds), other = 100, free = 21_000_000_000, largest = emptyList())

    /** No room left on the phone, or a file that is broken: every call throws. */
    var broken = false
    var reads = 0
    val cleared = mutableListOf<Set<StoredKind>>()

    /** Set: [clear] waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    /** Set: a [clear] ends so, whatever went. */
    var refusedAfter: Long? = null
    private val clearing = Mutex()

    /** Waits for a clear that runs. */
    override suspend fun usage(): StorageUsage = clearing.withLock {
        reads++
        if (broken) throw NotStoredException(IllegalStateException())
        usage
    }

    override suspend fun clear(kinds: Set<StoredKind>): ClearedContent =
        withContext(NonCancellable) { clearing.withLock { remove(kinds) } }

    private suspend fun remove(kinds: Set<StoredKind>): ClearedContent {
        cleared += kinds
        hold?.await()
        if (broken) throw NotStoredException(IllegalStateException())
        refusedAfter?.let {
            return ClearedContent(it, all = false)
        }
        val gone = usage.kinds.filterKeys { it in kinds }.values.sumOf { it.clearable }
        usage =
            usage.copy(
                kinds =
                    usage.kinds
                        .mapValues { (kind, amount) ->
                            if (kind in kinds) StoredAmount(amount.bytes - amount.clearable, 0) else amount
                        }
                        .filterValues { it.bytes > 0 },
                largest = emptyList(),
            )
        return ClearedContent(gone, all = true)
    }

    override val keeping = MutableStateFlow(MediaKeeping.Forever)

    override suspend fun setKeeping(keeping: MediaKeeping) {
        if (broken) throw NotStoredException(IllegalStateException())
        this.keeping.value = keeping
    }

    override val fileDownloads = MutableStateFlow(FileDownloads.AfterTap)

    override suspend fun setFileDownloads(downloads: FileDownloads) {
        if (broken) throw NotStoredException(IllegalStateException())
        fileDownloads.value = downloads
    }

    override val passedOn = MutableStateFlow(0L)
}
