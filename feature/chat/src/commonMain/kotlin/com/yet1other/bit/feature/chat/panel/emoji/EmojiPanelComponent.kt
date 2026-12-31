package com.yet1other.bit.feature.chat.panel.emoji

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent

/**
 * The emoji section of the composer: it takes the keyboard's place under the text field while it is open, with the
 * category tabs, the grid and a backspace. A tap adds the emoji to the text and the panel stays open, so several can be
 * typed in a row. It has no search, since a search field would bring the keyboard back over it.
 *
 * It shares the reaction picker's catalog, tabs and [EmojiPickerComponent.Model] (no emoji is ever "yours" here). It
 * lives in [com.yet1other.bit.feature.chat.main.ChatComponent.panelSlot]; the chat owns whether it is open.
 */
interface EmojiPanelComponent {
    val model: Value<EmojiPickerComponent.Model>

    /** A category tab: the UI scrolls the grid to its group. */
    fun onCategoryClicked(category: EmojiPickerComponent.EmojiCategory)

    fun onEmojiClicked(emoji: String)

    /** Deletes the emoji or letter before the cursor, or the selected text. */
    fun onBackspaceClicked()

    sealed interface Output {
        /** Type [emoji] at the composer's cursor. */
        data class Picked(val emoji: String) : Output

        data object Backspace : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): EmojiPanelComponent
    }
}
