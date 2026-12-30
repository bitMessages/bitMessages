package com.yet1other.bit.feature.chat.sheet.emoji.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory

internal interface EmojiPickerStore : Store<EmojiPickerStore.Intent, EmojiPickerStore.State, Nothing> {

    sealed interface Intent {
        data class ChangeQuery(val query: String) : Intent

        data class SelectCategory(val category: EmojiCategory) : Intent
    }

    data class State(
        val query: String = "",
        val category: EmojiCategory = EmojiCategory.Recent,
    )
}
