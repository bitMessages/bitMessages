package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

internal class FakeSaved : SavedMessagesRepository {
    /** No room left on the phone: the chat cannot be made. */
    var full = false

    override suspend fun chat(): ChatId {
        if (full) throw NotStoredException(IllegalStateException())
        return Chat
    }

    override val summary: Flow<SavedSummary> = emptyFlow()

    override suspend fun save(items: List<SavedItem>): Boolean = true

    override val eraseOnWipe = MutableStateFlow(true)

    override suspend fun setEraseOnWipe(erase: Boolean) {
        eraseOnWipe.value = erase
    }

    companion object {
        val Chat = ChatId(100)
    }
}
