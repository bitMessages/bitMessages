package com.yet1other.bit.feature.chat.sheet.emoji

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * The emoji picker for reactions (Reactions-more, Chat.dc.html "reaction-picker", "reaction-picker-search"): a search
 * field, the category tabs, then the groups as a grid. A tap adds the emoji; a highlighted one is yours and a tap
 * removes it. The sheet closes after a tap.
 *
 * The Default ([DefaultEmojiPickerComponent]) offers [EmojiCatalog]: English names, no skin tones. Names in the app
 * language, skin tones on long press and a history of your reactions for Recent come later.
 */
interface EmojiPickerComponent {
    val model: Value<Model>

    fun onQueryChanged(query: String)

    /** The clear button in the search field. */
    fun onQueryCleared()

    /** A category tab: the UI scrolls the grid to its group. */
    fun onCategoryClicked(category: EmojiCategory)

    fun onEmojiClicked(emoji: String)

    fun onDismissed()

    data class Model(
        val query: String,
        /** The query is not blank: one results group, no tabs ("Tap one to add it…" footer). */
        val searching: Boolean,
        /** The tabs in order, while browsing. */
        val categories: List<EmojiCategory>,
        /** The selected tab (filled icon). */
        val category: EmojiCategory,
        val groups: List<Group>,
    )

    data class Group(val title: GroupTitle, val emoji: List<Emoji>)

    sealed interface GroupTitle {
        data class Category(val category: EmojiCategory) : GroupTitle

        /** "6 results". */
        data class Results(val count: Int) : GroupTitle
    }

    /** [name]: for the screen reader ("fire"). [mine]: you reacted with it (highlighted; a tap removes it). */
    data class Emoji(val emoji: String, val name: String, val mine: Boolean)

    /** Tab icons: schedule, sentiment_satisfied, emoji_nature, emoji_food_beverage, emoji_transportation, … */
    enum class EmojiCategory {
        Recent,
        Smileys,
        Animals,
        Food,
        Travel,
        Activities,
        Objects,
        Symbols,
        Flags,
    }

    sealed interface Output {
        data object Dismissed : Output

        /** Adds [emoji], or removes it when it is yours. The parent closes the sheet. */
        data class Toggled(val emoji: String) : Output
    }

    fun interface Factory {
        /** [mine]: your reactions on the message. */
        operator fun invoke(
            componentContext: ComponentContext,
            mine: Set<String>,
            onOutput: (Output) -> Unit,
        ): EmojiPickerComponent
    }
}
