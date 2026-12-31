package com.yet1other.bit.feature.chat.photos

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Output
import com.yet1other.bit.feature.chat.photos.mapper.toModel
import com.yet1other.bit.feature.chat.photos.store.PhotosStore
import com.yet1other.bit.feature.chat.photos.store.PhotosStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

internal class DefaultPhotosComponent(
    componentContext: ComponentContext,
    storeFactory: PhotosStoreFactory,
    chat: ChatId,
    picked: List<PickedPhoto>,
    replyTo: MessageKey?,
    private val onOutput: (Output) -> Unit,
) : PhotosComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat, picked, replyTo) }

    override val model: Value<PhotosComponent.Model> = store.asValue().map { it.toModel() }

    /** Leaving in the middle of a Send would not stop it, and the chat could not tell that its reply is used up. */
    private val sendingBack = BackCallback(isEnabled = false) {}

    init {
        backHandler.register(sendingBack)
        lifecycle.doOnDestroy(store.asValue().subscribe { sendingBack.isEnabled = it.sending }::cancel)
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    PhotosStore.Label.Sent -> onOutput(Output.Sent)
                    PhotosStore.Label.Empty -> onOutput(Output.Closed)
                }
            }
        }
    }

    override fun onRemoveClicked(key: String) = store.accept(PhotosStore.Intent.Remove(key))

    override fun onCaptionChanged(caption: String) = store.accept(PhotosStore.Intent.ChangeCaption(caption))

    override fun onSendClicked() = store.accept(PhotosStore.Intent.Send)

    override fun onCloseClicked() {
        if (!store.state.sending) onOutput(Output.Closed)
    }

    override fun photo(key: String): ByteArray? =
        (store.state.photos.firstOrNull { it.key == key }?.result as? PhotosStore.Result.Ready)?.photo?.jpeg
}

@Inject
internal class DefaultPhotosComponentFactory(private val storeFactory: PhotosStoreFactory) : PhotosComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        picked: List<PickedPhoto>,
        replyTo: MessageKey?,
        onOutput: (Output) -> Unit,
    ): PhotosComponent = DefaultPhotosComponent(componentContext, storeFactory, chat, picked, replyTo, onOutput)
}
