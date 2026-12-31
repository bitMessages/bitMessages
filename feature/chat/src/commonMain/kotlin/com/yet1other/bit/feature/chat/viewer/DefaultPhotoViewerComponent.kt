package com.yet1other.bit.feature.chat.viewer

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent.Event
import com.yet1other.bit.feature.chat.viewer.mapper.toModel
import com.yet1other.bit.feature.chat.viewer.store.PhotoViewerStore
import com.yet1other.bit.feature.chat.viewer.store.PhotoViewerStoreFactory
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

internal class DefaultPhotoViewerComponent(
    componentContext: ComponentContext,
    storeFactory: PhotoViewerStoreFactory,
    private val chats: ChatRepository,
    private val shared: SharedPhotos,
    private val forward: ForwardComponent.Factory,
    wallClock: WallClock,
    private val chat: ChatId,
    first: MessageKey,
    known: List<ChatMessage>,
    uncovered: Set<MessageKey>,
    peer: PeerName,
    private val canForward: Boolean,
    private val onClosed: () -> Unit,
) : PhotoViewerComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat, first, known, uncovered) }
    private val scope = coroutineScope()
    private val zone
        get() = TimeZone.currentSystemDefault()

    private val sheetNavigation = SlotNavigation<MessageKey>()
    private val forwarded = MutableSharedFlow<Event>(extraBufferCapacity = 1)

    override val model: Value<PhotoViewerComponent.Model> =
        store.asValue().map {
            it.toModel(peer, canForward, zone, Instant.fromEpochMilliseconds(wallClock.nowEpochMs()))
        }

    override val events: Flow<Event> =
        merge(
            store.labels.mapNotNull { label ->
                when (label) {
                    PhotoViewerStore.Label.Empty -> null
                    PhotoViewerStore.Label.Saved -> Event.Saved
                    PhotoViewerStore.Label.SaveNotAllowed -> Event.SaveNotAllowed
                    PhotoViewerStore.Label.SaveFailed -> Event.SaveFailed
                    is PhotoViewerStore.Label.Share -> Event.Share(label.path)
                    PhotoViewerStore.Label.ShareFailed -> Event.ShareFailed
                }
            },
            forwarded,
        )

    /** Not saved: the page it is on is not either. */
    override val sheetSlot: Value<ChildSlot<*, ForwardComponent>> =
        childSlot(
            source = sheetNavigation,
            serializer = null,
            key = "ForwardSlot",
            handleBackButton = true,
            childFactory = { key, context -> forward(context, chat, listOf(key), ::onForwardOutput) },
        )

    init {
        scope.launch { store.labels.collect { if (it == PhotoViewerStore.Label.Empty) onClosed() } }
    }

    private fun onForwardOutput(output: ForwardComponent.Output) {
        sheetNavigation.dismiss()
        if (output !is ForwardComponent.Output.Sent) return
        scope.launch {
            val result = output.result.await()
            val done = result.asked > 0 && result.stored == result.asked
            forwarded.emit(
                if (done) Event.Forwarded(result.chats, result.toSavedOnly)
                else Event.ForwardFailed(result.toSavedOnly),
            )
        }
    }

    override fun onPhotoShown(key: MessageKey) = store.accept(PhotoViewerStore.Intent.Show(key))

    override suspend fun photo(key: MessageKey): ByteArray? {
        storing(
            onNotStored = {
                return null
            },
        ) {
            return chats.photoContent(chat, key)
        }
        return null
    }

    override fun onSaveClicked() = store.accept(PhotoViewerStore.Intent.Save)

    override fun onShareClicked() = store.accept(PhotoViewerStore.Intent.Share)

    override fun onShareEnded(path: String) = shared.delete(path)

    override fun onForwardClicked() {
        if (canForward) sheetNavigation.activate(store.state.current)
    }

    override fun onCloseClicked() = onClosed()
}

@Inject
internal class DefaultPhotoViewerComponentFactory(
    private val storeFactory: PhotoViewerStoreFactory,
    private val chats: ChatRepository,
    private val shared: SharedPhotos,
    private val forward: ForwardComponent.Factory,
    private val wallClock: WallClock,
) : PhotoViewerComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        first: MessageKey,
        known: List<ChatMessage>,
        uncovered: Set<MessageKey>,
        peer: PeerName,
        canForward: Boolean,
        onClosed: () -> Unit,
    ): PhotoViewerComponent =
        DefaultPhotoViewerComponent(
            componentContext,
            storeFactory,
            chats,
            shared,
            forward,
            wallClock,
            chat,
            first,
            known,
            uncovered,
            peer,
            canForward,
            onClosed,
        )
}
