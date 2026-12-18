package com.yet1other.bit.data.chat

import com.yet1other.bit.database.ChatById
import com.yet1other.bit.database.ChatSummaries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The announced nickname reaches the private chat's row and header, made safe to show. */
class ChatNicknameTest {

    private val peer = ByteArray(32) { 0x3F }

    private fun summary(nickname: String?) = ChatSummaries(
        chat_id = 1, peer_id = peer, nickname = nickname, last_activity = 10, pinned = 0, archived = 0, muted = 0,
        unread = 0, last_body = null, last_mine = false, last_status = null, last_at = null,
    )

    private fun header(nickname: String?) = ChatById(chat_id = 1, peer_id = peer, nickname = nickname)

    @Test
    fun theNicknameIsTheName() {
        val row = summary("Alex").toDomain(emptySet())
        assertEquals("Alex", row.nickname)
        assertEquals("Alex", row.name)
        assertEquals("Alex", header("Alex").toDomain(emptySet()).name)
    }

    @Test
    fun withNoNicknameTheCodeIsTheName() {
        val row = summary(null).toDomain(emptySet())
        assertNull(row.nickname)
        assertEquals(row.peerCode, row.name)
    }

    @Test
    fun bidiOverridesAndControlsAreRemoved() {
        assertEquals("Alex", summary("Al\u202Eex\u0007").toDomain(emptySet()).nickname)
        assertEquals("Alex", header("\u202DAlex").toDomain(emptySet()).nickname)
    }

    @Test
    fun aNicknameWithNothingVisibleFallsBackToTheCode() {
        val row = summary("\u202E\u0007 ").toDomain(emptySet())
        assertNull(row.nickname)
        assertEquals(row.peerCode, row.name)
    }
}
