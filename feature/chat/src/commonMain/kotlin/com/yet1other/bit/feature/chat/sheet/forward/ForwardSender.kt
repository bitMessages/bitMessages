package com.yet1other.bit.feature.chat.sheet.forward

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.forwardText
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first

/**
 * How a Forward ended: [asked] copies (messages times chats), of which [stored] are in Saved messages or in the Outbox,
 * over [chats] chats.
 */
data class ForwardResult(val chats: Int, val asked: Int, val stored: Int, val toSavedOnly: Boolean)

/** What goes to each chat, one after another. [count]: how many messages of the source it is. */
internal sealed interface ForwardItem {
    val count: Int

    data class Text(val item: SavedItem) : ForwardItem {
        override val count: Int
            get() = 1

        override fun toString(): String = "Text"
    }

    /** One photo, or those of an album; an album stays one. */
    class Photos(val messages: List<ChatMessage>, val caption: String) : ForwardItem {
        override val count: Int
            get() = messages.size
    }
}

/**
 * Owns a Forward once Send is pressed (handoff task 5). It lives for the app process, not for the sheet or the chat:
 * the sheet closes at once and the chat may close too, and the rest must still go. Each target is one coroutine of its
 * own; inside a target the messages go one after another, in list order. A chat that is gone (`NoSuchChat`), a message
 * that is refused (`Invalid`), a chat that takes no forwards (`NotAllowed`: the Live area) or a write that fails stops
 * nothing else; it only counts as not stored.
 *
 * A private chat gets each text as a new message of yours, sent with [forwardText], and photos with
 * [ChatRepository.sendPhotos]: no reply, reactions, original time or author, so the recipient cannot see that it was
 * forwarded. Saved messages gets the copies, the texts each with its author label ([SavedItem.from]); nothing of it
 * leaves the phone.
 */
@SingleIn(AppScope::class)
@Inject
internal class ForwardSender(
    private val chats: ChatRepository,
    private val saved: SavedMessagesRepository,
    dispatchers: AppDispatchers,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    /**
     * [read]: the messages of [source] as they are now, in list order; without one that was deleted meanwhile, and none
     * when they cannot be read. [savedChat]: the id of Saved messages, so a target with it is stored instead of sent.
     * The result comes once every copy was stored or refused; nobody has to wait for it.
     */
    fun send(
        source: ChatId,
        targets: List<ChatId>,
        savedChat: ChatId?,
        read: suspend () -> List<ForwardItem>,
    ): Deferred<ForwardResult> {
        val to = targets.distinct()
        return scope.async {
            var items = emptyList<ForwardItem>()
            storing(onNotStored = { Log.w(TAG, "nothing forwarded: the messages could not be read") }) {
                items = read()
            }
            val sending = to.map { target ->
                async { items.sumOf { store(source, target, it, toSaved = target == savedChat) } }
            }
            ForwardResult(
                chats = to.size,
                asked = to.size * items.sumOf { it.count },
                stored = sending.awaitAll().sum(),
                toSavedOnly = to.singleOrNull()?.let { it == savedChat } == true,
            )
        }
    }

    /** How many messages of [item] are in the database now. Nothing is logged, as they are private. */
    private suspend fun store(source: ChatId, target: ChatId, item: ForwardItem, toSaved: Boolean): Int =
        try {
            when (item) {
                is ForwardItem.Text ->
                    if (
                        if (toSaved) saved.save(listOf(item.item))
                        else chats.forwardText(target, item.item.text) == SendResult.Committed
                    )
                        1
                    else 0
                is ForwardItem.Photos -> storePhotos(source, target, item)
            }
        } catch (_: NotStoredException) {
            0
        }

    /** Read here, once per chat, so that a long selection is never in memory at once. */
    private suspend fun storePhotos(source: ChatId, target: ChatId, item: ForwardItem.Photos): Int {
        if (chats.chat(target).first()?.kind?.capabilities?.acceptsForwards != true) return 0
        val photos =
            item.messages.mapNotNull { message ->
                val photo = message.photo ?: return@mapNotNull null
                // Only a photo that another app made can be larger than ours.
                if (maxOf(photo.width, photo.height) > Photo.MAX_SIDE) return@mapNotNull null
                chats.photoContent(source, message.key)?.let { Photo(it, photo.width, photo.height, photo.blurhash) }
            }
        if (photos.isEmpty()) return 0
        return if (chats.sendPhotos(target, photos, item.caption) == SendResult.Committed) photos.size else 0
    }

    private companion object {
        const val TAG = "Forward"
    }
}
