package com.yet1other.bit.ui.screens.chat.main

import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.SystemEvent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SentMessagesTest {
    private val sent = SentMessages()

    private fun mine(id: String) = message(id, mine = true)

    private fun theirs(id: String) = message(id, mine = false)

    private fun message(id: String, mine: Boolean) =
        Item.Message(MessageKey(id), mine, Body.Text(id), time = "14:20", status = null)

    @Test
    fun theChatAsItOpensCountsAsNothingSent() {
        assertFalse(sent.follow(emptyList(), atEnd = false))
        assertFalse(sent.follow(listOf(theirs("1"), mine("2")), atEnd = true))
    }

    @Test
    fun aNewMessageOfYoursCountsOnce() {
        sent.follow(listOf(theirs("1")), atEnd = true)

        assertTrue(sent.follow(listOf(theirs("1"), mine("2")), atEnd = true))
        assertFalse(sent.follow(listOf(theirs("1"), mine("2")), atEnd = true))
    }

    @Test
    fun theFirstMessageOfAnEmptyChatCounts() {
        sent.follow(emptyList(), atEnd = true)

        assertTrue(sent.follow(listOf(mine("1")), atEnd = true))
    }

    @Test
    fun aMessageOfYoursCountsAlsoWithAnAnswerOrASystemLineAfterIt() {
        sent.follow(listOf(theirs("1")), atEnd = true)

        val line = Item.System("s", SystemEvent.WentOutOfRange, "14:20")
        assertTrue(sent.follow(listOf(theirs("1"), mine("2"), theirs("3"), line), atEnd = true))
    }

    @Test
    fun whatTheOtherPersonWritesDoesNotCount() {
        sent.follow(listOf(mine("1")), atEnd = true)

        assertFalse(sent.follow(listOf(mine("1"), theirs("2")), atEnd = true))
    }

    @Test
    fun anOlderMessageOfYoursLeftByADeleteDoesNotCount() {
        sent.follow(listOf(mine("1"), theirs("2")), atEnd = true)

        assertFalse(sent.follow(listOf(mine("1")), atEnd = true))
        assertTrue(sent.follow(listOf(mine("1"), mine("3")), atEnd = true), "the next one counts again")
    }

    @Test
    fun loadingTowardsTheEndDoesNotCount() {
        sent.follow(listOf(theirs("1")), atEnd = false)

        assertFalse(sent.follow(listOf(theirs("1"), mine("2")), atEnd = false))
        assertFalse(sent.follow(listOf(theirs("1"), mine("2"), mine("3")), atEnd = true))
    }
}
