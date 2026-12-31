package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Stores a changed text (ADR-048) for the app process: closing the chat right after the check mark must not stop it.
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatEditor(private val chats: ChatRepository, dispatchers: AppDispatchers) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    /** Null when the phone could not store it. */
    fun edit(chat: ChatId, key: MessageKey, text: String): Deferred<EditResult?> = scope.async {
        var result: EditResult? = null
        storing(onNotStored = {}) { result = chats.editText(chat, key, text) }
        // The chat may be closed by now, and then nobody else says it.
        if (result != EditResult.Done) Log.w(TAG, "edit not stored: ${result ?: "storage"}")
        result
    }

    private companion object {
        const val TAG = "Chat"
    }
}
