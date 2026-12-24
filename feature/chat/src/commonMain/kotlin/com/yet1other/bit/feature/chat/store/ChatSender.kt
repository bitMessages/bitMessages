package com.yet1other.bit.feature.chat.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Owns a text once Send is pressed: the chat may close at once, and the text still goes. Until it is stored it is also
 * the chat's draft, so it is always in one of the two places; a chat opened again meanwhile finds it in [sending] and
 * does not send it twice. A greeting takes the same one place per chat and leaves the draft alone. Lives for the app process, on the main thread like [ChatDrafts].
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatSender(
    private val chats: ChatRepository,
    private val drafts: ChatDrafts,
    dispatchers: AppDispatchers,
) {
    /** [result] is null when the text could not be stored. [greeting]: a wave, which was never the draft. */
    class Sending(val text: String, val replyTo: MessageKey?, val result: Deferred<SendResult?>, val greeting: Boolean)

    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }
    private val sending = HashMap<ChatId, Sending>()

    /** The send of [chat] that is not finished yet. */
    fun sending(chat: ChatId): Sending? = sending[chat]

    /** One at a time per chat: the caller asks [sending] first. The text is stored once [after] has ended. */
    fun send(chat: ChatId, text: String, replyTo: MessageKey?, after: Job, greeting: Boolean = false): Sending {
        val result = CompletableDeferred<SendResult?>()
        val started = Sending(text, replyTo, result, greeting)
        sending[chat] = started
        scope.launch {
            var sent: SendResult? = null
            try {
                after.join()
                sent = store(chat, text, replyTo)
                // What was typed meanwhile is the new draft and stays.
                if (!greeting && sent.isStored && drafts[chat] == text) drafts[chat] = ""
            } finally {
                // Also when it was cancelled: the chat waits for this and could not send again.
                sending -= chat
                result.complete(sent)
            }
        }
        return started
    }

    private suspend fun store(chat: ChatId, text: String, replyTo: MessageKey?): SendResult? = try {
        chats.sendText(chat, text, replyTo)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "text not stored (${e::class.simpleName})")
        null
    }

    private companion object {
        const val TAG = "Chat"
    }
}

/** OutOfArea: nobody took it, and the message is in the list as not sent. */
internal val SendResult?.isStored: Boolean get() = this == SendResult.Committed || this == SendResult.OutOfArea
