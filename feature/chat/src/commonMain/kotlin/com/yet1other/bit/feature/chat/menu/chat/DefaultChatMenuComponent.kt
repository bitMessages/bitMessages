package com.yet1other.bit.feature.chat.menu.chat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.menu.chat.ChatMenuComponent.ChatMenuItem
import com.yet1other.bit.feature.chat.menu.chat.ChatMenuComponent.Output
import dev.zacsweers.metro.Inject

/** What works today: View profile and Search; Saved messages ([saved]) has Search only. */
internal class DefaultChatMenuComponent(
    componentContext: ComponentContext,
    saved: Boolean,
    private val onOutput: (Output) -> Unit,
) : ChatMenuComponent, ComponentContext by componentContext {

    override val model: Value<ChatMenuComponent.Model> = MutableValue(
        ChatMenuComponent.Model(if (saved) listOf(ChatMenuItem.Search) else listOf(ChatMenuItem.ViewProfile, ChatMenuItem.Search)),
    )

    override fun onItemClicked(item: ChatMenuItem) {
        if (item in model.value.items) onOutput(Output.ItemClicked(item))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultChatMenuComponentFactory : ChatMenuComponent.Factory {
    override fun invoke(componentContext: ComponentContext, saved: Boolean, onOutput: (Output) -> Unit): ChatMenuComponent =
        DefaultChatMenuComponent(componentContext, saved, onOutput)
}
