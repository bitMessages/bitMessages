package com.yet1other.bit.feature.chat.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Tells the repository that the user opened a chat, so that the clean-up of strangers leaves it alone (ADR-055 §7.6).
 * The user may close the chat at once, and it still counts. Lives for the app process, on the main thread like
 * [ChatSender].
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatOpener(
    private val chats: ChatRepository,
    dispatchers: AppDispatchers,
) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    /** Ends when it is stored, or could not be: a send that waits for it must go in both cases. */
    fun open(chat: ChatId): Job = scope.launch {
        try {
            chats.markOpened(chat)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "chat not marked as opened (${e::class.simpleName})")
        }
    }

    private companion object {
        const val TAG = "Chat"
    }
}
