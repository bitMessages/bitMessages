package com.yet1other.bit.feature.chat.sendfile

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
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.Output
import com.yet1other.bit.feature.chat.sendfile.mapper.toModel
import com.yet1other.bit.feature.chat.sendfile.store.SendFileStore
import com.yet1other.bit.feature.chat.sendfile.store.SendFileStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

internal class DefaultSendFileComponent(
    componentContext: ComponentContext,
    storeFactory: SendFileStoreFactory,
    chat: ChatId,
    picked: PickedFile,
    replyTo: MessageKey?,
    private val onOutput: (Output) -> Unit,
) : SendFileComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat, picked, replyTo) }

    override val model: Value<SendFileComponent.Model> = store.asValue().map { it.toModel() }

    /** Leaving in the middle of a Send would not stop it, and the chat could not tell that its reply is used up. */
    private val sendingBack = BackCallback(isEnabled = false) {}

    init {
        backHandler.register(sendingBack)
        lifecycle.doOnDestroy(store.asValue().subscribe { sendingBack.isEnabled = it.sending }::cancel)
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    SendFileStore.Label.Sent -> onOutput(Output.Sent)
                }
            }
        }
    }

    override fun onCaptionChanged(caption: String) = store.accept(SendFileStore.Intent.ChangeCaption(caption))

    override fun onSendClicked() = store.accept(SendFileStore.Intent.Send)

    override fun onCloseClicked() {
        if (!store.state.sending) onOutput(Output.Closed)
    }
}

@Inject
internal class DefaultSendFileComponentFactory(private val storeFactory: SendFileStoreFactory) :
    SendFileComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        picked: PickedFile,
        replyTo: MessageKey?,
        onOutput: (Output) -> Unit,
    ): SendFileComponent = DefaultSendFileComponent(componentContext, storeFactory, chat, picked, replyTo, onOutput)
}
