package com.yet1other.bit.feature.chat.photos.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.photos.PhotosSender
import com.yet1other.bit.feature.chat.photos.PickedPhoto
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
internal class PhotosStoreFactory(
    private val storeFactory: StoreFactory,
    private val encoder: PhotoEncoder,
    private val copies: PhotoCopies,
    private val sender: PhotosSender,
    private val dispatchers: AppDispatchers,
) {
    /**
     * Not kept in the state: [picked] is good for one reading, at once. From here on this discards what it does not
     * take.
     */
    fun create(chat: ChatId, picked: List<PickedPhoto>, replyTo: MessageKey?): PhotosStore {
        val taken = picked.take(PhotoLimits.MAX_ALBUM).withIndex().associate { (index, photo) -> "$index" to photo }
        picked.drop(PhotoLimits.MAX_ALBUM).forEach(PickedPhoto::discard)
        return object :
            PhotosStore,
            Store<PhotosStore.Intent, PhotosStore.State, PhotosStore.Label> by storeFactory.create(
                name = "PhotosStore",
                initialState =
                    PhotosStore.State(taken.keys.map { PhotosStore.Chosen(it) }, leftOut = picked.size > taken.size),
                bootstrapper = SimpleBootstrapper(PhotosStore.Action.Prepare),
                executorFactory = { ExecutorImpl(chat, taken, replyTo) },
                reducer = ReducerImpl,
            ) {}
    }

    private inner class ExecutorImpl(
        private val chat: ChatId,
        picked: Map<String, PickedPhoto>,
        private val replyTo: MessageKey?,
    ) :
        CoroutineExecutor<
            PhotosStore.Intent,
            PhotosStore.Action,
            PhotosStore.State,
            PhotosStore.Msg,
            PhotosStore.Label,
        >() {

        /** Not begun yet. */
        private val waiting = LinkedHashMap(picked)

        override fun executeAction(action: PhotosStore.Action) {
            when (action) {
                // One after the other: a decoded camera picture takes tens of megabytes.
                PhotosStore.Action.Prepare ->
                    scope.launch {
                        while (true) {
                            val key = waiting.keys.firstOrNull() ?: break
                            val photo = waiting.remove(key) ?: break
                            dispatch(PhotosStore.Msg.Prepared(key, prepare(photo)))
                        }
                    }
            }
        }

        /** The copy is gone when this ends, however it ends. */
        private suspend fun prepare(photo: PickedPhoto): PhotosStore.Result {
            val path = copies.newPath()
            try {
                if (!withContext(dispatchers.io) { photo.copyTo(path) }) return PhotosStore.Result.Unreadable
                return when (val result = encoder.encode(path)) {
                    is PhotoResult.Done -> PhotosStore.Result.Ready(result.photo)
                    PhotoResult.Unreadable -> PhotosStore.Result.Unreadable
                }
            } finally {
                copies.delete(path)
                photo.discard()
            }
        }

        override fun dispose() {
            super.dispose()
            waiting.values.forEach(PickedPhoto::discard)
            waiting.clear()
        }

        override fun executeIntent(intent: PhotosStore.Intent) {
            when (intent) {
                is PhotosStore.Intent.Remove ->
                    if (!state().sending) {
                        waiting.remove(intent.key)?.discard()
                        dispatch(PhotosStore.Msg.Removed(intent.key))
                        if (state().photos.isEmpty()) publish(PhotosStore.Label.Empty)
                    }
                is PhotosStore.Intent.ChangeCaption ->
                    if (!state().sending) dispatch(PhotosStore.Msg.CaptionChanged(intent.caption))
                PhotosStore.Intent.Send -> send()
            }
        }

        private fun send() {
            val state = state()
            if (!state.canSend) return
            dispatch(PhotosStore.Msg.Sending)
            val sending = sender.send(chat, state.ready, state.caption.trim(), replyTo)
            scope.launch {
                when (sending.await()) {
                    // OutOfArea is the Live area's, which takes no photos; it is stored there.
                    SendResult.Committed,
                    SendResult.OutOfArea -> publish(PhotosStore.Label.Sent)
                    SendResult.Invalid,
                    SendResult.NoSuchChat,
                    SendResult.NotAllowed,
                    null -> dispatch(PhotosStore.Msg.NotSent)
                }
            }
        }
    }

    private object ReducerImpl : Reducer<PhotosStore.State, PhotosStore.Msg> {
        override fun PhotosStore.State.reduce(msg: PhotosStore.Msg): PhotosStore.State =
            when (msg) {
                is PhotosStore.Msg.Prepared ->
                    copy(photos = photos.map { if (it.key == msg.key) it.copy(result = msg.result) else it })
                is PhotosStore.Msg.Removed -> copy(photos = photos.filter { it.key != msg.key })
                is PhotosStore.Msg.CaptionChanged -> copy(caption = msg.caption, notSent = false)
                PhotosStore.Msg.Sending -> copy(sending = true, notSent = false)
                PhotosStore.Msg.NotSent -> copy(sending = false, notSent = true)
            }
    }
}
