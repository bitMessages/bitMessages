package com.yet1other.bit.feature.chat.sheet.emoji

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Emoji
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Group
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.GroupTitle
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Output

/**
 * For Compose previews and UI tests: [query] "fire" is the design's search frame; [mine] 🙏 is "reaction-picker".
 * Typing searches the sample catalog; a tap toggles the emoji and reports [Output.Toggled].
 */
class PreviewEmojiPickerComponent(
    query: String = "",
    mine: Set<String> = setOf("🙏"),
    private val onOutput: (Output) -> Unit = {},
) : EmojiPickerComponent {

    private var mine: Set<String> = mine
    private var category = EmojiCategory.Recent
    private val current = MutableValue(modelOf(query))
    override val model: Value<EmojiPickerComponent.Model> = current

    override fun onQueryChanged(query: String) {
        current.value = modelOf(query)
    }

    override fun onQueryCleared() = onQueryChanged("")

    override fun onCategoryClicked(category: EmojiCategory) {
        this.category = category
        current.value = modelOf(current.value.query)
    }

    override fun onEmojiClicked(emoji: String) {
        mine = if (emoji in mine) mine - emoji else mine + emoji
        current.value = modelOf(current.value.query)
        onOutput(Output.Toggled(emoji))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)

    private fun modelOf(query: String): EmojiPickerComponent.Model {
        val searching = query.isNotBlank()
        val groups =
            if (searching) {
                val found = PreviewEmojiCatalog.search(query).map { Emoji(it.emoji, it.name, it.emoji in mine) }
                listOf(Group(GroupTitle.Results(found.size), found))
            } else {
                val recent = PreviewEmojiCatalog.recent.map { Emoji(it, PreviewEmojiCatalog.nameOf(it), it in mine) }
                listOf(Group(GroupTitle.Category(EmojiCategory.Recent), recent)) +
                    PreviewEmojiCatalog.categories.map { (category, entries) ->
                        Group(GroupTitle.Category(category), entries.map { Emoji(it.emoji, it.name, it.emoji in mine) })
                    }
            }
        return EmojiPickerComponent.Model(
            query = query,
            searching = searching,
            categories = EmojiCategory.entries,
            category = category,
            groups = groups,
        )
    }
}
