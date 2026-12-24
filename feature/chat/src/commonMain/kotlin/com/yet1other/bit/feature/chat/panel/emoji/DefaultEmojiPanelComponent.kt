package com.yet1other.bit.feature.chat.panel.emoji

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.feature.chat.panel.emoji.EmojiPanelComponent.Output
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.mapper.toModel
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStore
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStoreFactory
import dev.zacsweers.metro.Inject

/** The reaction picker's store (the selected tab) with no query and nothing marked as yours. */
internal class DefaultEmojiPanelComponent(
    componentContext: ComponentContext,
    storeFactory: EmojiPickerStoreFactory,
    private val onOutput: (Output) -> Unit,
) : EmojiPanelComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<EmojiPickerComponent.Model> = store.asValue().map { it.toModel(mine = emptySet()) }

    override fun onCategoryClicked(category: EmojiCategory) =
        store.accept(EmojiPickerStore.Intent.SelectCategory(category))

    override fun onEmojiClicked(emoji: String) = onOutput(Output.Picked(emoji))

    override fun onBackspaceClicked() = onOutput(Output.Backspace)
}

@Inject
internal class DefaultEmojiPanelComponentFactory(
    private val storeFactory: EmojiPickerStoreFactory,
) : EmojiPanelComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): EmojiPanelComponent =
        DefaultEmojiPanelComponent(componentContext, storeFactory, onOutput)
}
