package com.yet1other.bit.feature.chat.photos

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.chat.store.ChatOpener
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** Stores an album for the app process: closing the page or the chat right after Send must not stop it. */
@SingleIn(AppScope::class)
@Inject
internal class PhotosSender(
    private val chats: ChatRepository,
    private val opener: ChatOpener,
    dispatchers: AppDispatchers,
) {
    /** Lazy: the graph is built where there may be no main thread yet (host tests of the launch). */
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main.immediate) }

    /** Null when the phone could not store them. */
    fun send(chat: ChatId, photos: List<Photo>, caption: String, replyTo: MessageKey?): Deferred<SendResult?> =
        scope.async {
            opener.open(chat).join()
            var result: SendResult? = null
            storing(onNotStored = {}) { result = chats.sendPhotos(chat, photos, caption, replyTo) }
            // The page may be closed by now, and then nobody else says it.
            if (result != SendResult.Committed) Log.w(TAG, "photos not sent: ${result ?: "storage"}")
            result
        }

    private companion object {
        const val TAG = "Chat"
    }
}
