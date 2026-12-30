package com.yet1other.bit.feature.chat.sheet.emoji

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Output
import com.yet1other.bit.feature.chat.sheet.emoji.mapper.toModel
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStore
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStoreFactory
import dev.zacsweers.metro.Inject

/** A tap reports [Output.Toggled] and the parent closes the sheet, so [mine] never changes while it is open. */
internal class DefaultEmojiPickerComponent(
    componentContext: ComponentContext,
    storeFactory: EmojiPickerStoreFactory,
    mine: Set<String>,
    private val onOutput: (Output) -> Unit,
) : EmojiPickerComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<EmojiPickerComponent.Model> = store.asValue().map { it.toModel(mine) }

    override fun onQueryChanged(query: String) = store.accept(EmojiPickerStore.Intent.ChangeQuery(query))

    override fun onQueryCleared() = onQueryChanged("")

    override fun onCategoryClicked(category: EmojiCategory) =
        store.accept(EmojiPickerStore.Intent.SelectCategory(category))

    override fun onEmojiClicked(emoji: String) = onOutput(Output.Toggled(emoji))

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultEmojiPickerComponentFactory(
    private val storeFactory: EmojiPickerStoreFactory,
) : EmojiPickerComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        mine: Set<String>,
        onOutput: (Output) -> Unit,
    ): EmojiPickerComponent = DefaultEmojiPickerComponent(componentContext, storeFactory, mine, onOutput)
}
