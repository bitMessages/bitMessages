package com.yet1other.bit.data.saved

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.chat.DefaultChatRepository
import com.yet1other.bit.database.SavedMessages
import com.yet1other.bit.database.SavedReactionsOfChat
import com.yet1other.bit.database.SavedSummary
import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.saved.NewSaved
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.database.saved.SavedReactionsResult
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.messaging.Messaging
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Saved messages: notes and copies stay on this phone; nothing reaches messaging. */
class SavedMessagesRepositoryTest {
    private val dao = FakeSavedDao()
    private val values = MutableStateFlow(emptyMap<String, String>())
    private val settingDao = object : SettingDao {
        override fun value(key: String): Flow<String?> = values.map { it[key] }
        override suspend fun put(key: String, value: String) {
            values.value += key to value
        }
    }
    private var next = 0
    private val saved = DefaultSavedMessagesRepository(
        saved = dao,
        settings = settingDao,
        wall = WallClock { 1_000 },
        random = RandomBytes { size -> ByteArray(size) { (++next).toByte() } },
    )

    /** Any call to messaging, the other DAOs or the settings fails the test. */
    private val chats = DefaultChatRepository(
        chats = forbidden(),
        messages = forbidden(),
        messaging = forbidden<Messaging>(),
        settings = forbidden<SettingsRepository>(),
        saved = saved,
    )

    @Test
    fun aNoteIsStoredAndNeverSent() = runTest {
        val id = saved.chat()

        assertEquals(SendResult.Committed, chats.sendText(id, "  buy bread  ", replyTo = MessageKey("00")))
        assertEquals(SendResult.Invalid, chats.sendText(id, "   ", replyTo = null))

        val message = chats.messages(id).first().single()
        assertEquals("buy bread", message.text)
        assertTrue(message.mine)
        assertNull(message.status)
        assertNull(message.replyTo)
        val header = chats.chat(id).first()!!
        assertEquals(ChatKind.Saved, header.kind)
        assertFalse(header.nearby)
        chats.markRead(id)
        chats.setTyping(id, typing = true)
    }

    @Test
    fun forwardedCopiesKeepTheirOrderAndAuthorLabel() = runTest {
        assertTrue(saved.save(listOf(SavedItem("one", from = "3F2A"), SavedItem("two", from = null))))
        assertFalse(saved.save(listOf(SavedItem("x".repeat(5_000), from = null))))

        val messages = chats.messages(saved.chat()).first()
        assertEquals(listOf("one", "two"), messages.map { it.text })
        assertEquals(listOf("3F2A", null), messages.map { it.forwardedFrom })
        assertEquals("two", saved.summary.first().lastText)
    }

    @Test
    fun aTextThatCannotBeStoredDoesNotStopTheOthers() = runTest {
        assertFalse(saved.save(listOf(SavedItem("one", from = null), SavedItem("  ", from = "3F2A"), SavedItem("two", from = null))))
        assertFalse(saved.save(listOf(SavedItem(" ", from = null))))

        assertEquals(listOf("one", "two"), chats.messages(saved.chat()).first().map { it.text })
    }

    @Test
    fun deletingASavedMessageStaysOnThisPhone() = runTest {
        saved.save(listOf(SavedItem("one", from = null)))
        val key = chats.messages(saved.chat()).first().single().key

        assertEquals(DeleteMessagesResult.Committed(1), chats.deleteMessages(saved.chat(), listOf(key), forEveryone = true))
        assertTrue(chats.messages(saved.chat()).first().isEmpty())
    }

    @Test
    fun theWipeSwitchIsOnByDefault() = runTest {
        assertTrue(saved.eraseOnWipe.first())
        saved.setEraseOnWipe(false)
        assertFalse(saved.eraseOnWipe.first())
    }

    private inline fun <reified T : Any> forbidden(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("unexpected ${method.name}")
        } as T
}

private class FakeSavedDao : SavedDao {
    private val chatId = 42L
    private var made = false
    private val rows = MutableStateFlow(emptyList<SavedMessages>())

    override suspend fun ensureChat(nowMs: Long): Long {
        made = true
        return chatId
    }

    override fun summary(): Flow<SavedSummary?> = rows.map { list ->
        if (!made) null else SavedSummary(chatId, 0, list.lastOrNull()?.body, list.lastOrNull()?.sort_key, 0, 0, 0)
    }

    override fun messages(): Flow<List<SavedMessages>> = rows

    override suspend fun isSavedChat(chatId: Long): Boolean = made && chatId == this.chatId

    override suspend fun insert(rows: List<NewSaved>) {
        made = true
        this.rows.value += rows.mapIndexed { i, row ->
            SavedMessages(row.messageId, row.body, row.atMs + this.rows.value.size + i, row.from, row.replyTo, null, false)
        }
    }

    override suspend fun restoreOnce(rows: List<NewSaved>, nowMs: Long) = insert(rows)

    override suspend fun delete(messageIds: List<ByteArray>): Int {
        val before = rows.value.size
        rows.value = rows.value.filterNot { row -> messageIds.any { it.contentEquals(row.message_id) } }
        return before - rows.value.size
    }

    override fun reactions(): Flow<List<SavedReactionsOfChat>> = MutableStateFlow(emptyList())

    override suspend fun setReactions(target: ByteArray, emoji: List<String>, eventId: ByteArray, version: Long): SavedReactionsResult =
        SavedReactionsResult.Committed
}
