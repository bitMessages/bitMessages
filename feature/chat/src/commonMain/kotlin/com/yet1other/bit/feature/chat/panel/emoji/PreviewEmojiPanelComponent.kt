package com.yet1other.bit.feature.chat.panel.emoji

import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.panel.emoji.EmojiPanelComponent.Output
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.PreviewEmojiPickerComponent

/** For Compose previews and UI tests: the sample catalog; a tap reports [Output.Picked]. */
class PreviewEmojiPanelComponent(
    private val onOutput: (Output) -> Unit = {},
) : EmojiPanelComponent {

    private val picker = PreviewEmojiPickerComponent(mine = emptySet())

    override val model: Value<EmojiPickerComponent.Model> = picker.model

    override fun onCategoryClicked(category: EmojiCategory) = picker.onCategoryClicked(category)

    override fun onEmojiClicked(emoji: String) = onOutput(Output.Picked(emoji))

    override fun onBackspaceClicked() = onOutput(Output.Backspace)
}
