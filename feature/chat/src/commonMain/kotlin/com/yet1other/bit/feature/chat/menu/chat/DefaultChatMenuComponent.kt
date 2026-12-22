package com.yet1other.bit.feature.chat.menu.chat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.menu.chat.ChatMenuComponent.ChatMenuItem
import com.yet1other.bit.feature.chat.menu.chat.ChatMenuComponent.Output
import dev.zacsweers.metro.Inject

/** What works today: Search, and View profile when there is one ([hasProfile]). */
internal class DefaultChatMenuComponent(
    componentContext: ComponentContext,
    hasProfile: Boolean,
    private val onOutput: (Output) -> Unit,
) : ChatMenuComponent, ComponentContext by componentContext {

    override val model: Value<ChatMenuComponent.Model> = MutableValue(
        ChatMenuComponent.Model(listOfNotNull(ChatMenuItem.ViewProfile.takeIf { hasProfile }, ChatMenuItem.Search)),
    )

    override fun onItemClicked(item: ChatMenuItem) {
        if (item in model.value.items) onOutput(Output.ItemClicked(item))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultChatMenuComponentFactory : ChatMenuComponent.Factory {
    override fun invoke(componentContext: ComponentContext, hasProfile: Boolean, onOutput: (Output) -> Unit): ChatMenuComponent =
        DefaultChatMenuComponent(componentContext, hasProfile, onOutput)
}
