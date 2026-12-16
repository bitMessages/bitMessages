package com.yet1other.bit.wipe

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.vault.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * C10 "Also erase Saved messages" switched off (ADR-052): an emergency wipe keeps Saved messages. Everything else
 * goes as before; the identity, the chats and the database are always erased.
 *
 * The wipe's first step runs [clear], then [copy]. [clear] empties the entry an earlier wipe may have left, and a
 * wipe whose clear failed has failed. [copy] then fills it only when the user's choice was read and is "keep". The
 * next graph [attach]ed after a finished wipe (Android after its restart, iOS after its reset) puts the copies back
 * as new rows, switches the setting off again, then clears the entry.
 *
 * Erase is the fallback: a choice that is missing or cannot be read, and a copy that fails or is slower than
 * [KEEP_MILLIS], leave the entry empty. Nothing here is logged: these are the user's notes.
 *
 * Limits: the copies get the time of the restore, not their own; files and voice notes are not in Saved messages yet.
 * The entry shares the identity's store until `KeyVault.wipeAll()` comes; then it moves to a store of its own, where
 * [clear] also destroys the key (ADR-052).
 *
 * [wipePending]: the wipe marker exists. Nothing is put back while a wipe is unfinished.
 */
internal class SavedKeep(
    private val secrets: SecretStore,
    private val scope: CoroutineScope,
    private val wipePending: () -> Boolean,
) {

    private class Source(val saved: SavedMessagesRepository, val chats: ChatRepository)

    @Volatile
    private var source: Source? = null

    @Volatile
    private var restoring: Job? = null

    /** The graph built now: what the next wipe keeps, and where a copy kept by the last wipe goes back. */
    fun attach(saved: SavedMessagesRepository, chats: ChatRepository) {
        source = Source(saved, chats)
        // After a wipe that failed the entry may be what it could not clear, not what the user chose to keep.
        if (!wipePending()) restoring = scope.launch { restore(saved) }
    }

    /** Empties the entry. Throws when it could not, so the wipe's step fails; no time limit. */
    suspend fun clear() {
        restoring?.cancel()
        secrets.put(ENTRY, "")
    }

    /** After [clear], before the database seal. Throws only when a copy that failed could not be cleared again. */
    suspend fun copy() {
        // The graph that is wiped is cut off from the next database: it is never read again.
        val now = source ?: return
        source = null
        val finished = try {
            withTimeoutOrNull(KEEP_MILLIS) {
                if (!now.saved.eraseOnWipe.first()) {
                    val messages = now.chats.messages(now.saved.chat()).first()
                    secrets.put(ENTRY, encode(messages.filter { it.text.isNotEmpty() }.map { SavedItem(it.text, it.forwardedFrom) }))
                }
                true
            } ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        // The store runs writes in order and a cancelled one may still land: this clear is queued after it.
        if (!finished) clear()
    }

    private suspend fun restore(saved: SavedMessagesRepository) {
        try {
            val kept = secrets.get(ENTRY)?.takeIf { it.isNotEmpty() } ?: return
            val items = decode(kept)
            // Saved first, the entry emptied last: a kill in between saves twice rather than loses the notes.
            if (items != null) {
                if (!saved.save(items)) return
                saved.setEraseOnWipe(false)
            }
            secrets.put(ENTRY, "")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Tried again at the next launch.
        }
    }

    internal companion object {
        /** Beside the identity entry, which the wipe empties; this one it fills or empties itself. */
        const val ENTRY = "saved.keep.v1"
        const val KEEP_MILLIS = 1_500L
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
                val text = runCatching { Base64.decode(parts[0]).decodeToString() }.getOrElse { return null }
                val from = if (parts[1] == NO_AUTHOR) null else runCatching { Base64.decode(parts[1]).decodeToString() }.getOrElse { return null }
                SavedItem(text, from)
            }
        }
    }
}
