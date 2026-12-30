package com.yet1other.bit.feature.chat.sheet.text

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class DefaultSelectTextComponent(
    componentContext: ComponentContext,
    histories: ChatHistoryRepository,
    chat: ChatId,
    key: MessageKey,
    text: String,
    private val onDismissedCallback: () -> Unit,
) : SelectTextComponent, ComponentContext by componentContext {

    override val model: Value<SelectTextComponent.Model> = MutableValue(SelectTextComponent.Model(text))

    init {
        coroutineScope().launch {
            histories.message(chat, key).first { it == null }
            onDismissed()
        }
    }

    override fun onDismissed() = onDismissedCallback()
}

@Inject
internal class DefaultSelectTextComponentFactory(private val histories: ChatHistoryRepository) :
    SelectTextComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        key: MessageKey,
        text: String,
        onDismissed: () -> Unit,
    ): SelectTextComponent = DefaultSelectTextComponent(componentContext, histories, chat, key, text, onDismissed)
}
