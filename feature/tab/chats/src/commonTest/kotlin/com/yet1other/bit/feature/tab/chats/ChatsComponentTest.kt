package com.yet1other.bit.feature.tab.chats

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Output
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.DefaultArchiveComponentFactory
import com.yet1other.bit.feature.tab.chats.page.archive.store.ArchiveStoreFactory
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.store.ChatsStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsComponentTest {

    private val at = Instant.parse("2026-11-27T18:00:00Z")
    private val chats = MutableStateFlow(
        listOf(
            ChatSummary(ChatId(1), "AAAA", nearby = true, lastMessage = null, lastActivity = at),
            ChatSummary(ChatId(2), "BBBB", nearby = true, lastMessage = null, lastActivity = at),
        ),
    )
    private val pinned = mutableListOf<Pair<Set<ChatId>, Boolean>>()
    private val archived = mutableListOf<Pair<Set<ChatId>, Boolean>>()
    private val muted = mutableListOf<Pair<Set<ChatId>, Boolean>>()

    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = chats
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override fun messages(id: ChatId): Flow<List<ChatMessage>> = emptyFlow()
        override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.Committed
        override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) = SetReactionsResult.Committed
        override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) = DeleteMessagesResult.Committed(0)
        override suspend fun markRead(chat: ChatId) = Unit
        override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) {
            pinned += chats to on
        }
        override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) {
            archived += chats to on
            this@ChatsComponentTest.chats.value =
                this@ChatsComponentTest.chats.value.map { if (it.id in chats) it.copy(archived = on, pinned = false) else it }
        }
        override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) {
            muted += chats to on
            this@ChatsComponentTest.chats.value =
                this@ChatsComponentTest.chats.value.map { if (it.id in chats) it.copy(muted = on) else it }
        }
        override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
    }

    private val bluetooth = object : BluetoothAccess {
        override val permission = MutableStateFlow(BluetoothPermission.Granted)
        override suspend fun request() = BluetoothPermission.Granted
        override fun openSettings() = Unit
        override fun openLocationSettings() = Unit
    }

    private val live = object : LiveRepository {
        override val area: Flow<LiveArea> = MutableStateFlow(LiveArea(inArea = 0))
        override fun entries(): Flow<List<LiveEntry>> = emptyFlow()
        override suspend fun send(text: String, replyTo: MessageKey?) = LiveSendResult.OutOfArea
    }

    private val saved = object : SavedMessagesRepository {
        override suspend fun chat() = ChatId(99)
        override val summary: Flow<SavedSummary> = emptyFlow()
        override suspend fun save(items: List<SavedItem>) = true
        override val eraseOnWipe: Flow<Boolean> = emptyFlow()
        override suspend fun setEraseOnWipe(erase: Boolean) = Unit
    }

    private val networkSheet = NetworkSheetComponent.Factory { _, _, _ -> error("not opened in these tests") }
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private lateinit var component: ChatsComponent

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val lifecycle = LifecycleRegistry().apply { resume() }
        component = ChatsComponentFactory(
            ChatsStoreFactory(DefaultStoreFactory(), repository, bluetooth, live, saved),
            networkSheet,
            DefaultArchiveComponentFactory(ArchiveStoreFactory(DefaultStoreFactory(), repository)),
        )(DefaultComponentContext(lifecycle, backHandler = back)) { outputs += it }
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun selected() = component.model.value.selection?.ids

    @Test
    fun aTapOpensTheChatOutsideSelectionAndSelectsInsideIt() {
        component.onChatClicked(ChatId(1))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(1))), outputs)

        component.onChatLongClicked(ChatId(1))
        component.onChatClicked(ChatId(2))
        component.onChatLongClicked(ChatId(2)) // a long press while selecting does not unselect

        assertEquals(setOf(ChatId(1), ChatId(2)), selected())
        assertEquals(1, outputs.size, "no chat opened while selecting")
    }

    @Test
    fun backEndsSelectionBeforeItLeavesTheTab() {
        assertFalse(back.isEnabled)

        component.onChatLongClicked(ChatId(1))
        assertTrue(back.isEnabled)
        assertTrue(back.back())

        assertNull(selected())
        assertFalse(back.isEnabled)
    }

    @Test
    fun theSelectionBarActsOnTheSelectedChatsAndASwipeOnOne() {
        component.onChatLongClicked(ChatId(1))
        component.onChatClicked(ChatId(2))
        component.onSelectionAction(ChatAction.Pin)
        assertNull(selected())

        component.onChatAction(ChatId(2), ChatAction.Archive)

        assertEquals(listOf(setOf(ChatId(1), ChatId(2)) to true), pinned)
        assertEquals(listOf(setOf(ChatId(2)) to true), archived)
        assertEquals(1, component.model.value.archived)
    }

    @Test
    fun cancellingTheSelectionChangesNoChat() {
        component.onChatLongClicked(ChatId(1))
        component.onSelectionCancelled()

        assertNull(selected())
        assertEquals(emptyList(), pinned)
    }

    private fun archivePage(): ArchiveComponent =
        assertIs<ChatsComponent.Page.Archive>(component.pageSlot.value.child?.instance).component

    @Test
    fun theArchivedRowOpensThePageWithTheArchivedChatsAndBackClosesIt() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        assertNull(component.pageSlot.value.child)

        component.onArchivedClicked()
        val page = archivePage()
        assertEquals(listOf("BBBB"), page.model.value.rows.map { it.name })
        assertEquals(setOf(ArchiveComponent.Action.Unarchive, ArchiveComponent.Action.Mute), page.model.value.actions)

        assertTrue(back.back())
        assertNull(component.pageSlot.value.child)

        component.onArchivedClicked()
        archivePage().onBackClicked()
        assertNull(component.pageSlot.value.child)
    }

    @Test
    fun aChatOpensFromTheArchivedPageWhichStaysUnderIt() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        component.onArchivedClicked()

        archivePage().onChatClicked(ChatId(2))

        assertEquals(listOf<Output>(Output.OpenChat(ChatId(2))), outputs)
        archivePage()
    }

    @Test
    fun onTheArchivedPageMuteTurnsOnAndOffAndUnarchiveTakesTheChatBack() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        component.onArchivedClicked()
        val page = archivePage()

        page.onChatAction(ChatId(2), ArchiveComponent.Action.Mute)
        assertTrue(page.model.value.rows.single().muted)
        page.onChatAction(ChatId(2), ArchiveComponent.Action.Mute)
        page.onChatAction(ChatId(2), ArchiveComponent.Action.Unarchive)

        assertEquals(listOf(setOf(ChatId(2)) to true, setOf(ChatId(2)) to false), muted)
        assertEquals(listOf(setOf(ChatId(2)) to true, setOf(ChatId(2)) to false), archived)
        assertEquals(emptyList(), page.model.value.rows)
        assertNull(component.model.value.archived)
    }
}
