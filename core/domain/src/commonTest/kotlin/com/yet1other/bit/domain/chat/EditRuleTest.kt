package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.VoiceState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Which message offers Edit (ADR-048). */
class EditRuleTest {
    private val sent = Instant.fromEpochMilliseconds(1_700_000_000_000)
    private val private = ChatKind.Private("3F2A")
    private val own = ChatMessage(MessageKey("aa"), "Hi", mine = true, status = null, at = sent)

    @Test
    fun aPrivateMessageFor48Hours() {
        assertTrue(own.canBeEdited(private, sent + 2.days))
        assertFalse(own.canBeEdited(private, sent + 2.days + 1.milliseconds))
    }

    @Test fun aNoteAlways() = assertTrue(own.canBeEdited(ChatKind.Saved, sent + 400.days))

    @Test fun neverInTheLiveArea() = assertFalse(own.canBeEdited(ChatKind.Live, sent))

    @Test
    fun onlyYourOwnText() {
        val now = sent + 1.seconds
        val voice = MessageVoice(3.seconds, listOf(1), VoiceState.Complete, partsHere = 1, parts = 1)
        assertFalse(own.copy(mine = false).canBeEdited(private, now))
        assertFalse(own.copy(text = "", voice = voice).canBeEdited(private, now))
        assertFalse(own.copy(text = "", needsUpdate = true).canBeEdited(private, now))
        assertFalse(own.copy(forwardedFrom = "3F2A").canBeEdited(ChatKind.Saved, now))
    }
}
