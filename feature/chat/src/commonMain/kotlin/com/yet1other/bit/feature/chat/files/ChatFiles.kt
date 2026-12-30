package com.yet1other.bit.feature.chat.files

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.chat.store.ChatOpener
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/** Sends and saves files for the app process: closing the page or the chat right after the tap must not stop it. */
@SingleIn(AppScope::class)
@Inject
internal class ChatFiles(
    private val chats: ChatRepository,
    private val opener: ChatOpener,
    private val dispatchers: AppDispatchers,
) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    /** [path] is the caller's to delete once this has ended. Null when the phone could not store it. */
    fun send(chat: ChatId, path: String, name: String, caption: String, replyTo: MessageKey?): Deferred<SendResult?> =
        scope.async {
            opener.open(chat).join()
            var result: SendResult? = null
            storing(onNotStored = {}) { result = chats.sendFile(chat, path, name, caption, replyTo) }
            // The page may be closed by now, and then nobody else says it.
            if (result != SendResult.Committed) Log.w(TAG, "file not sent: ${result ?: "storage"}")
            result
        }

    /** The path of a readable copy, which the repository deletes. Null when there is none to give. */
    suspend fun copy(chat: ChatId, key: MessageKey): String? {
        var path: String? = null
        storing(onNotStored = {}) { path = chats.openableFile(chat, key) }
        return path
    }

    fun save(chat: ChatId, key: MessageKey, place: FilePlace): Deferred<Boolean> = scope.async {
        withContext(dispatchers.io) { place.save { copy(chat, key) } }
    }

    private companion object {
        const val TAG = "Chat"
    }
}
