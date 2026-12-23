package com.yet1other.bit.feature.chat.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.MessageKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Owns Clear history once it is confirmed: the user may close the chat at once, and the messages still go. Lives for
 * the app process, on the main thread like [ChatSender].
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatClearer(
    private val chats: ChatRepository,
    dispatchers: AppDispatchers,
) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    /** Deletes [keys] of [chat] on this phone, as Delete does without "for everyone". */
    fun clear(chat: ChatId, keys: List<MessageKey>) {
        if (keys.isEmpty()) return
        scope.launch {
            try {
                chats.deleteMessages(chat, keys, forEveryone = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "history not cleared (${e::class.simpleName})")
            }
        }
    }

    private companion object {
        const val TAG = "Chat"
    }
}
