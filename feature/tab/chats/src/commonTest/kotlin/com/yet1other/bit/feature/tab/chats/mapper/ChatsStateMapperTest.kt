package com.yet1other.bit.feature.tab.chats.mapper

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.feature.tab.chats.store.ChatsStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class ChatsStateMapperTest {

    private val at = Instant.parse("2026-12-18T10:00:00Z")
    private val sam = ChatSummary(ChatId(1), "7C41", nearby = true, lastMessage = null, lastActivity = at, nickname = "sam")
    private val unnamed = ChatSummary(ChatId(2), "3F2A", nearby = true, lastMessage = null, lastActivity = at)

    private fun rows(query: String = "") =
        ChatsStore.State(chats = listOf(sam, unnamed), query = query).toModel(TimeZone.UTC, at)
            .sections.flatMap { it.rows }

    @Test
    fun aPrivateChatIsNamedByThePeersNicknameElseByItsCode() {
        val (named, coded) = rows().sortedBy { it.id.value }

        assertEquals("sam", named.name)
        assertEquals("S", named.initials)
        assertEquals(0x7C % 8, named.colorIndex, "the colour stays the key's")
        assertEquals("3F2A", coded.name)
        assertEquals("3", coded.initials)
    }

    @Test
    fun aSearchFindsThePeerByItsNickname() {
        assertEquals(listOf(ChatId(1)), rows("SA").map { it.id })
        assertEquals(listOf(ChatId(2)), rows("3f").map { it.id })
    }
}
