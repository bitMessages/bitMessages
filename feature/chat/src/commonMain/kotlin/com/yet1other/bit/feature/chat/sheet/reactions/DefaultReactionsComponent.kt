package com.yet1other.bit.feature.chat.sheet.reactions

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent.Output
import com.yet1other.bit.feature.chat.sheet.reactions.mapper.toModel
import com.yet1other.bit.feature.chat.sheet.reactions.store.ReactionsStore
import com.yet1other.bit.feature.chat.sheet.reactions.store.ReactionsStoreFactory
import dev.zacsweers.metro.Inject

/** The rows follow the message, so a removal shows once the parent has changed your reactions. */
internal class DefaultReactionsComponent(
    componentContext: ComponentContext,
    storeFactory: ReactionsStoreFactory,
    chat: ChatId,
    key: MessageKey,
    private val onOutput: (Output) -> Unit,
) : ReactionsComponent, ComponentContext by componentContext {

    private val store: ReactionsStore = instanceKeeper.getStore { storeFactory.create(chat, key) }

    override val model: Value<ReactionsComponent.Model> = store.asValue().map { it.toModel() }

    override fun onRemoveClicked(emoji: String) {
        if (emoji in store.state.message?.reactions?.mine.orEmpty()) onOutput(Output.Removed(emoji))
    }

    override fun onAddClicked() = onOutput(Output.AddReaction)

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultReactionsComponentFactory(
    private val storeFactory: ReactionsStoreFactory,
) : ReactionsComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        key: MessageKey,
        onOutput: (Output) -> Unit,
    ): ReactionsComponent = DefaultReactionsComponent(componentContext, storeFactory, chat, key, onOutput)
}
