package com.yet1other.bit.feature.chat.viewer.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatHistory
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.GoTo
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.HistoryWindow
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.chat.main.store.inOrder
import com.yet1other.bit.feature.chat.main.store.inRows
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import com.yet1other.bit.feature.chat.viewer.SaveResult
import com.yet1other.bit.feature.chat.viewer.SharedPhotos
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class PhotoViewerStoreFactory(
    private val storeFactory: StoreFactory,
    private val histories: ChatHistoryRepository,
    private val chats: ChatRepository,
    private val export: PhotoExport,
    private val shared: SharedPhotos,
) {
    fun create(
        chat: ChatId,
        first: MessageKey,
        known: List<ChatMessage>,
        uncovered: Set<MessageKey>,
    ): PhotoViewerStore =
        object :
            PhotoViewerStore,
            Store<PhotoViewerStore.Intent, PhotoViewerStore.State, PhotoViewerStore.Label> by storeFactory.create(
                name = "PhotoViewerStore",
                initialState = PhotoViewerStore.State(known.viewed(uncovered), first),
                bootstrapper = SimpleBootstrapper(PhotoViewerStore.Action.Watch),
                executorFactory = { ExecutorImpl(chat, first, uncovered) },
                reducer = ReducerImpl,
            ) {}

    /** The window is the viewer's own: the list under it stays where it is. */
    private inner class ExecutorImpl(
        private val chat: ChatId,
        first: MessageKey,
        private val uncovered: Set<MessageKey>,
    ) :
        CoroutineExecutor<
            PhotoViewerStore.Intent,
            PhotoViewerStore.Action,
            PhotoViewerStore.State,
            PhotoViewerStore.Msg,
            PhotoViewerStore.Label,
        >() {
        private val history: ChatHistory = histories.history(chat, HistoryPlace.Message(first))
        private var window: HistoryWindow? = null

        override fun executeAction(action: PhotoViewerStore.Action) {
            when (action) {
                PhotoViewerStore.Action.Watch -> scope.launch { history.window.collect(::onWindow) }
            }
        }

        private suspend fun onWindow(next: HistoryWindow) {
            val current = state().current
            val photos = next.entries.viewed(uncovered)
            val here = photos.any { it.key == current }
            // Out of the window, which holds only so much: it comes back around the photo.
            if (
                !here &&
                    next.entries.none { it.key == current } &&
                    history.goTo(HistoryPlace.Message(current)) != GoTo.Gone
            )
                return
            window = next
            if (here) {
                val changed = photos != state().photos
                dispatch(PhotoViewerStore.Msg.Photos(photos, current))
                if (changed) loadMore()
                return
            }
            // Deleted: the next one takes its place, or the one before.
            val before = state().photos.map { it.key }
            val at = before.indexOf(current)
            val left = photos.mapTo(HashSet()) { it.key }
            val near =
                (before.drop(at + 1).firstOrNull { it in left })
                    ?: before.take(at.coerceAtLeast(0)).lastOrNull { it in left }
                    ?: photos.lastOrNull()?.key
            if (near == null) publish(PhotoViewerStore.Label.Empty)
            else dispatch(PhotoViewerStore.Msg.Photos(photos, near))
        }

        /**
         * One step at the first photo that is known, and one at the last: a long stretch without photos is not read to
         * its end.
         */
        private fun loadMore() {
            val now = window ?: return
            val state = state()
            if (now.hasOlder && state.photos.firstOrNull()?.key == state.current) history.loadOlder()
            if (now.hasNewer && state.photos.lastOrNull()?.key == state.current) history.loadNewer()
        }

        override fun executeIntent(intent: PhotoViewerStore.Intent) {
            when (intent) {
                is PhotoViewerStore.Intent.Show -> {
                    val state = state()
                    if (intent.key == state.current || state.photos.none { it.key == intent.key }) return
                    dispatch(PhotoViewerStore.Msg.Shown(intent.key))
                    loadMore()
                }
                PhotoViewerStore.Intent.Save ->
                    withPhoto(onFailed = PhotoViewerStore.Label.SaveFailed) { jpeg ->
                        when (export.save(jpeg)) {
                            SaveResult.Saved -> PhotoViewerStore.Label.Saved
                            SaveResult.NotAllowed -> PhotoViewerStore.Label.SaveNotAllowed
                            SaveResult.Failed -> PhotoViewerStore.Label.SaveFailed
                        }
                    }
                PhotoViewerStore.Intent.Share ->
                    withPhoto(onFailed = PhotoViewerStore.Label.ShareFailed) { jpeg ->
                        shared.copy(jpeg)?.let { PhotoViewerStore.Label.Share(it) }
                    }
            }
        }

        private fun withPhoto(onFailed: PhotoViewerStore.Label, use: suspend (ByteArray) -> PhotoViewerStore.Label?) {
            if (state().busy) return
            val key = state().current
            dispatch(PhotoViewerStore.Msg.Busy(on = true))
            scope.launch {
                var jpeg: ByteArray? = null
                storing(onNotStored = {}) { jpeg = chats.photoContent(chat, key) }
                publish(jpeg?.let { use(it) } ?: onFailed)
                dispatch(PhotoViewerStore.Msg.Busy(on = false))
            }
        }
    }

    private object ReducerImpl : Reducer<PhotoViewerStore.State, PhotoViewerStore.Msg> {
        override fun PhotoViewerStore.State.reduce(msg: PhotoViewerStore.Msg): PhotoViewerStore.State =
            when (msg) {
                is PhotoViewerStore.Msg.Photos -> copy(photos = msg.photos, current = msg.current)
                is PhotoViewerStore.Msg.Shown -> copy(current = msg.key)
                is PhotoViewerStore.Msg.Busy -> copy(busy = msg.on)
            }
    }
}

/** The photos to swipe through, those of an album in the order of its grid. */
private fun List<ChatEntry>.viewed(uncovered: Set<MessageKey>): List<ChatMessage> =
    inRows().flatMap { it.filterIsInstance<ChatMessage>().inOrder() }.filter { it.canBeViewed(uncovered) }

private fun ChatMessage.canBeViewed(uncovered: Set<MessageKey>): Boolean =
    photo?.let { it.state == PhotoState.Complete && (!it.covered || key in uncovered) } == true
