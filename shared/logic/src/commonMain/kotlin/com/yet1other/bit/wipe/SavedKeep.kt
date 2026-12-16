package com.yet1other.bit.wipe

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.vault.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * C10 "Also erase Saved messages" switched off (ADR draft 051): an emergency wipe keeps Saved messages. Everything
 * else goes as before; the identity, the chats and the database are always erased.
 *
 * In the wipe's first step, before the database is sealed, [beforeSeal] copies the Saved messages of the attached
 * graph into one entry of the secret store, the store the wipe leaves standing apart from the identity entry. With the
 * switch on, that entry is emptied instead. The next graph [attach]ed (Android after its restart, iOS after its reset)
 * puts the copies back as new rows, switches the setting off again, then empties the entry.
 *
 * The wipe must never wait on this or fail because of it: [beforeSeal] gives up after [KEEP_MILLIS] and swallows
 * every error, and then whatever the entry held stays as it was. A wipe resumed at launch has no graph, so it keeps
 * what an earlier step copied. Nothing here is logged: these are the user's notes.
 *
 * Limits: the copies get the time of the restore, not their own; files and voice notes are not in Saved messages yet.
 * `KeyVault.wipeAll()` (ADR-005), when it comes, must leave [ENTRY] alone or this moves to its own store.
 */
internal class SavedKeep(private val secrets: SecretStore, private val scope: CoroutineScope) {

    private class Source(val saved: SavedMessagesRepository, val chats: ChatRepository)

    @Volatile
    private var source: Source? = null

    /** The graph built now: what the next wipe keeps, and where a copy kept by the last wipe goes back. */
    fun attach(saved: SavedMessagesRepository, chats: ChatRepository) {
        source = Source(saved, chats)
        scope.launch { restore(saved) }
    }

    /** Wipe step 1, after the radio fence and before the database seal. Never throws but a cancellation. */
    suspend fun beforeSeal() {
        // The graph that is wiped is cut off from the next database: it is never read again.
        val now = source ?: return
        source = null
        try {
            withTimeout(KEEP_MILLIS) {
                if (now.saved.eraseOnWipe.first()) {
                    secrets.put(ENTRY, "")
                } else {
                    val messages = now.chats.messages(now.saved.chat()).first()
                    secrets.put(ENTRY, encode(messages.filter { it.text.isNotEmpty() }.map { SavedItem(it.text, it.forwardedFrom) }))
                }
            }
        } catch (_: TimeoutCancellationException) {
            // Too slow: the wipe goes on without it.
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed copy never stops the wipe.
        }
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
