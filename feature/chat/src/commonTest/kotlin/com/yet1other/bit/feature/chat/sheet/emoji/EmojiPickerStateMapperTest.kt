package com.yet1other.bit.feature.chat.sheet.emoji

import com.yet1other.bit.feature.chat.QuickReaction
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.GroupTitle
import com.yet1other.bit.feature.chat.sheet.emoji.mapper.toModel
import com.yet1other.bit.feature.chat.sheet.emoji.store.EmojiPickerStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmojiPickerStateMapperTest {

    @Test
    fun recentPutsYourOtherReactionsBeforeTheQuickSix() {
        val model = EmojiPickerStore.State().toModel(mine = setOf("🔥", "👍"))

        assertFalse(model.searching)
        val recent = model.groups.first()
        assertEquals(GroupTitle.Category(EmojiCategory.Recent), recent.title)
        assertEquals(listOf("🔥") + QuickReaction.entries.map { it.emoji }, recent.emoji.map { it.emoji })
        assertEquals(setOf("🔥", "👍"), recent.emoji.filter { it.mine }.map { it.emoji }.toSet())
        assertEquals(EmojiCatalog.categories.size + 1, model.groups.size, "Recent, then every category")
    }

    @Test
    fun aQueryShowsOneResultsGroupWithItsCount() {
        val model = EmojiPickerStore.State(query = "red heart").toModel(mine = setOf("❤️"))

        assertTrue(model.searching)
        val results = model.groups.single()
        assertEquals(GroupTitle.Results(results.emoji.size), results.title)
        assertTrue(results.emoji.any { it.emoji == "❤️" && it.mine })
    }
}
