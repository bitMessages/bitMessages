package com.yet1other.bit.feature.chat.sheet.emoji.mapper

import com.yet1other.bit.feature.chat.sheet.emoji.EmojiCatalog
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Emoji
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Group
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.GroupTitle
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStore

/**
 * Browsing: Recent (your reactions on this message first, so each can be removed, then the quick six) and every
 * category. Searching: one results group.
 */
internal fun EmojiPickerStore.State.toModel(mine: Set<String>): EmojiPickerComponent.Model {
    fun emoji(value: String, name: String = EmojiCatalog.nameOf(value)) = Emoji(value, name, value in mine)
    val searching = query.isNotBlank()
    val groups =
        if (searching) {
            val found = EmojiCatalog.search(query).map { emoji(it.emoji, it.name) }
            listOf(Group(GroupTitle.Results(found.size), found))
        } else {
            val recent = (mine.filter { it !in EmojiCatalog.recent } + EmojiCatalog.recent).map { emoji(it) }
            listOf(Group(GroupTitle.Category(EmojiCategory.Recent), recent)) +
                EmojiCatalog.categories.map { (category, entries) ->
                    Group(GroupTitle.Category(category), entries.map { emoji(it.emoji, it.name) })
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
