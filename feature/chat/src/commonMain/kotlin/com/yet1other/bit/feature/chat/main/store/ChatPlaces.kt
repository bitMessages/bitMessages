package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatPlace
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Stores where the list of a chat stood when it was left (order 3, B4), which may be the last thing the chat does. Held
 * here until stored, so a chat that opens again at once has it. Lives for the app process, on the main thread like
 * [ChatDrafts].
 */
@SingleIn(AppScope::class)
@Inject
internal class ChatPlaces(private val repository: ChatDraftRepository, dispatchers: AppDispatchers) {
    private class Left(val place: ChatPlace?)

    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }
    private val left = HashMap<ChatId, Left>()
    private val writing = HashSet<ChatId>()

    /** Null at the end of the chat, and when the phone cannot read. */
    suspend fun load(chat: ChatId): ChatPlace? {
        left[chat]?.let {
            return it.place
        }
        var place: ChatPlace? = null
        storing(onNotStored = { Log.w(TAG, "place not read") }) { place = repository.place(chat) }
        return place
    }

    /** Null: the list stood at the end. Writes of one chat go one at a time, the newest last. */
    fun leave(chat: ChatId, place: ChatPlace?) {
        left[chat] = Left(place)
        if (!writing.add(chat)) return
        scope.launch {
            try {
                while (true) {
                    val next = left[chat] ?: return@launch
                    storing(
                        onNotStored = {
                            Log.w(TAG, "place not stored")
                            return@launch
                        },
                    ) {
                        repository.setPlace(chat, next.place)
                    }
                    if (left[chat] === next) left -= chat
                }
            } finally {
                writing -= chat
            }
        }
    }

    private companion object {
        const val TAG = "Chat"
    }
}
