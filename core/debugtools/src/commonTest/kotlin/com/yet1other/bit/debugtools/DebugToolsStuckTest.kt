package com.yet1other.bit.debugtools

import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** ADR-031 decision item 1: `bitmessage://debug/stuck?on=1|0` drives the forced D6 toggle and logs its state. */
class DebugToolsStuckTest {
    private val calls = mutableListOf<Boolean>()
    private val logged = mutableListOf<String>()
    private val tools = DebugTools(NoMessaging, { "" }, forceStuckReopen = calls::add, log = logged::add)

    @Test
    fun onOneArmsAndOnZeroDisarms() {
        tools.handle("bitmessage://debug/stuck?on=1")
        tools.handle("bitmessage://debug/stuck?on=0")

        assertEquals(listOf(true, false), calls)
        assertEquals(listOf("debug: stuck reopen on (deep link)", "debug: stuck reopen off (deep link)"), logged)
    }

    @Test
    fun anythingButOnOneTurnsItOff() {
        tools.handle("bitmessage://debug/stuck")
        tools.handle("bitmessage://debug/stuck?on=yes")

        assertEquals(listOf(false, false), calls)
    }

    @Test
    fun otherCommandsDoNotTouchIt() {
        tools.handle("bitmessage://debug/drop")
        tools.handle("bitmessage://debug/stuckReopen?on=1")

        assertEquals(emptyList(), calls)
    }

    private object NoMessaging : Messaging {
        override val nearby: StateFlow<Set<PeerId>> = MutableStateFlow(emptySet())

        override suspend fun sendText(
            chatId: Long,
            text: String,
            replyTo: com.yet1other.bit.messaging.model.MessageId?,
        ) = SendTextResult.NoSuchChat

        override suspend fun sendVoice(
            chatId: Long,
            note: com.yet1other.bit.messaging.model.VoiceNote,
            replyTo: com.yet1other.bit.messaging.model.MessageId?,
        ) = com.yet1other.bit.messaging.model.SendVoiceResult.NoSuchChat

        override suspend fun setReactions(target: com.yet1other.bit.messaging.model.MessageId, emoji: List<String>) =
            com.yet1other.bit.messaging.model.SetReactionsResult.NoSuchMessage

        override val typing = kotlinx.coroutines.flow.MutableStateFlow(emptySet<com.yet1other.bit.transport.PeerId>())

        override suspend fun markReadUpTo(chatId: Long, upTo: com.yet1other.bit.messaging.model.MessageId) = Unit

        override suspend fun setTyping(chatId: Long, typing: Boolean) = Unit

        override suspend fun deleteMessages(
            ids: List<com.yet1other.bit.messaging.model.MessageId>,
            forEveryone: Boolean,
        ) = com.yet1other.bit.messaging.model.DeleteMessagesResult.Committed(0)

        override suspend fun chatWith(peer: PeerId) = 0L
    }
}
