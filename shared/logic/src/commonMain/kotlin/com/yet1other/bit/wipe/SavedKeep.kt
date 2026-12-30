package com.yet1other.bit.wipe

import com.yet1other.bit.data.saved.SavedRestore
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.vault.ErasableSecretStore
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * C10 "Also erase Saved messages" switched off (ADR-052): an emergency wipe keeps Saved messages. Everything else goes
 * as before; the identity, the chats and the database are always erased.
 *
 * The copy is alone in its [store], so to clear it is to erase the store with its platform key, and the wipe of the
 * identity leaves it alone. The wipe's first step runs [clear], for what an earlier wipe may have left, then [copy]; a
 * wipe whose clear failed has failed. [copy] fills the store only when the user's choice was read and is "keep". The
 * next graph [attach]ed after a finished wipe (Android after its restart, iOS after its reset) puts the copies back as
 * new rows, switches the setting off again, then erases the store.
 *
 * Erase is the fallback: a choice that is missing or cannot be read, and a copy that fails or is slower than
 * [KEEP_MILLIS], leave the store empty. Nothing here is logged: these are the user's notes.
 *
 * Limits: the copies get the time of the restore, not their own; files are not in Saved messages yet. Voice notes are
 * never copied: an emergency wipe always erases them (ADR-052 amendment 1, SavedToKeep).
 *
 * [wipePending]: the wipe marker exists. Nothing is put back while a wipe is unfinished.
 */
internal class SavedKeep(
    private val store: ErasableSecretStore,
    private val scope: CoroutineScope,
    private val wipePending: () -> Boolean,
) {

    @Volatile private var restoring: Job? = null

    /** Around each erase, so that a restore which was cancelled cannot erase what the wipe copies after it. */
    private val erasing = Mutex()

    /** The graph built now: where a copy kept by the last wipe goes back. */
    fun attach(saved: SavedRestore) {
        // After a wipe that failed the copy may be what it could not clear, not what the user chose to keep.
        if (!wipePending()) restoring = scope.launch { restore(saved) }
    }

    /** Erases the copy. Throws when it could not, so the wipe's step fails. The caller limits the time. */
    suspend fun clear() {
        restoring?.cancel()
        erasing.withLock { store.erase() }
    }

    /**
     * After [clear]. [read] gives what the user chose to keep, null for nothing; it may block, and one that is too slow
     * is left behind. Throws only when a copy that failed could not be cleared again.
     */
    suspend fun copy(read: suspend () -> List<SavedItem>?) {
        val finished =
            try {
                withTimeoutOrNull(KEEP_MILLIS) {
                    scope.async { read() }.await()?.let { store.put(ENTRY, encode(it)) }
                    true
                } ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // An Error too: notes too large for the memory must not keep the wipe from the keys.
                false
            }
        // The store runs writes in order and a cancelled one may still land: this clear is queued after it.
        if (!finished) clear()
    }

    private suspend fun restore(saved: SavedRestore) {
        try {
            val kept = store.get(ENTRY) ?: return
            // Stored first, the store erased last, so a kill in between loses nothing. The database remembers that it
            // was done: when the copy stays, the next launch only erases it, whatever the user has changed since.
            decode(kept)?.let { saved.restoreOnce(it) }
            erasing.withLock {
                currentCoroutineContext().ensureActive()
                store.erase()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Tried again at the next launch.
        }
    }

    internal companion object {
        const val ENTRY = "saved.keep.v1"

        /** To read the notes, to make the platform key anew after [clear], and to store the copy. */
        const val KEEP_MILLIS = 2_500L
        private const val HEADER = "v1"
        private const val NO_AUTHOR = "-"

        /** One line per message, in list order: the text and the author label, each Base64, or "-" for none. */
        @OptIn(ExperimentalEncodingApi::class)
        fun encode(items: List<SavedItem>): String = buildString {
            append(HEADER)
            for (item in items) {
                append('\n').append(Base64.encode(item.text.encodeToByteArray()))
                append('\t').append(item.from?.let { Base64.encode(it.encodeToByteArray()) } ?: NO_AUTHOR)
            }
        }

        /** Null when [kept] is not an entry this version wrote. */
        @OptIn(ExperimentalEncodingApi::class)
        fun decode(kept: String): List<SavedItem>? {
            val lines = kept.split('\n')
            if (lines.first() != HEADER) return null
            return lines.drop(1).map { line ->
                val parts = line.split('\t')
                if (parts.size != 2) return null
                val text = runCatching {
                    Base64.decode(parts[0]).decodeToString()
                }
                    .getOrElse {
                        return null
                    }
                val from =
                    if (parts[1] == NO_AUTHOR) null
                    else
                        runCatching { Base64.decode(parts[1]).decodeToString() }
                            .getOrElse {
                                return null
                            }
                SavedItem(text, from)
            }
        }
    }
}
