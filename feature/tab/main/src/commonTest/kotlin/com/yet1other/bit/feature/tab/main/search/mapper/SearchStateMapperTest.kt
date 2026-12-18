package com.yet1other.bit.feature.tab.main.search.mapper

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class SearchStateMapperTest {

    private val at = Instant.parse("2026-12-18T10:00:00Z")

    @Test
    fun aPeerIsFoundAndMarkedByItsNickname() {
        val chats = listOf(
            ChatSummary(ChatId(1), "7C41", nearby = true, lastMessage = null, lastActivity = at, nickname = "Tamar"),
            ChatSummary(ChatId(2), "3F2A", nearby = false, lastMessage = null, lastActivity = at),
        )

        val hit = chats.search("mar").single()
        assertEquals(ChatId(1), hit.id)
        assertEquals("Tamar", hit.name)
        assertEquals("T", hit.initials)
        assertEquals(2 until 5, hit.nameMatch)
        assertEquals(0x7C % 8, hit.colorIndex, "the colour stays the key's")
        assertEquals("3F2A", chats.search("3f2").single().name)
    }
}
