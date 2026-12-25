package com.yet1other.bit.feature.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.ChatDraft
import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatPlace
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.chat.store.ChatDrafts
import com.yet1other.bit.feature.chat.store.ChatPlaces
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The database of [ChatDraftRepository] for a test: it outlives a [ChatDrafts], as the file outlives the app process. */
internal class TestDrafts : ChatDraftRepository {
    override val drafts = MutableStateFlow(emptyMap<ChatId, ChatDraft>())
    val places = mutableMapOf<ChatId, ChatPlace>()

    /** Every text that was written, and every place, in order; null removes it. */
    val writes = mutableListOf<String?>()
    val placeWrites = mutableListOf<ChatPlace?>()

    /** The phone refuses everything. */
    var full = false

    /** Run before a call reads or writes: to hold it. */
    var onRead: suspend () -> Unit = {}
    var onWrite: suspend () -> Unit = {}
    var onPlace: suspend () -> Unit = {}

    private fun room() {
        if (full) throw NotStoredException(IllegalStateException())
    }

    override suspend fun draft(chat: ChatId): ChatDraft? {
        val now = drafts.value[chat]
        onRead()
        room()
        return now
    }

    override suspend fun setDraft(chat: ChatId, draft: ChatDraft?) {
        onWrite()
        room()
        writes += draft?.text
        drafts.update { if (draft == null) it - chat else it + (chat to draft) }
    }

    override suspend fun place(chat: ChatId): ChatPlace? {
        onPlace()
        room()
        return places[chat]
    }

    override suspend fun setPlace(chat: ChatId, place: ChatPlace?) {
        onWrite()
        room()
        placeWrites += place
        if (place == null) places -= chat else places[chat] = place
    }
}

/** A new process over [stored]. */
internal fun testChatDrafts(stored: ChatDraftRepository = TestDrafts()) = ChatDrafts(stored, WallClock { 0 }, AppDispatchers())

internal fun testChatPlaces(stored: ChatDraftRepository = TestDrafts()) = ChatPlaces(stored, AppDispatchers())
