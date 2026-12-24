package com.yet1other.bit.feature.chat.sheet.forward

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.forwardText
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

/**
 * How a Forward ended: [asked] copies (texts times chats), of which [stored] are in Saved messages or in the Outbox,
 * over [chats] chats.
 */
data class ForwardResult(val chats: Int, val asked: Int, val stored: Int, val toSavedOnly: Boolean)

/**
 * Owns a Forward once Send is pressed (handoff task 5). It lives for the app process, not for the sheet or the chat:
 * the sheet closes at once and the chat may close too, and the rest must still go. Each target is one coroutine of
 * its own; inside a target the texts go one after another, in list order. A chat that is gone (`NoSuchChat`), a text
 * that is refused (`Invalid`), a chat that takes no forwards (`NotAllowed`: the Live area) or a write that fails stops nothing else; it only counts as not stored.
 *
 * A private chat gets each text as a new message of yours, sent with [forwardText]: no reply, reactions, original time
 * or author, so the recipient cannot see that it was forwarded. Saved messages gets the copies, each with its author
 * label ([SavedItem.from]); nothing of it leaves the phone.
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
     * [read]: the texts as they are now, in list order; without one that was deleted meanwhile, and none when they cannot be read.
     * [savedChat]: the id of Saved messages, so a target with it is stored instead of sent. The result comes once every
     * copy was stored or refused; nobody has to wait for it.
     */
    fun send(targets: List<ChatId>, savedChat: ChatId?, read: suspend () -> List<SavedItem>): Deferred<ForwardResult> {
        val to = targets.distinct()
        return scope.async {
            var items = emptyList<SavedItem>()
            storing(onNotStored = { Log.w(TAG, "nothing forwarded: the texts could not be read") }) { items = read() }
            val sending = to.map { target -> async { items.count { store(target, it, toSaved = target == savedChat) } } }
            ForwardResult(
                chats = to.size,
                asked = to.size * items.size,
                stored = sending.awaitAll().sum(),
                toSavedOnly = to.singleOrNull()?.let { it == savedChat } == true,
            )
        }
    }

    /** True once [item] is in the database. Nothing is logged, as the texts are private. */
    private suspend fun store(target: ChatId, item: SavedItem, toSaved: Boolean): Boolean = try {
        if (toSaved) {
            saved.save(listOf(item))
        } else {
            chats.forwardText(target, item.text) == SendResult.Committed
        }
    } catch (_: NotStoredException) {
        false
    }

    private companion object {
        const val TAG = "Forward"
    }
}
