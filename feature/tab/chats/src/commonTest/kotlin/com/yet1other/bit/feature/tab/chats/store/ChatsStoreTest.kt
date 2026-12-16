package com.yet1other.bit.feature.tab.chats.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.LastMessage
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.mapper.toModel
import com.yet1other.bit.feature.tab.chats.mapper.toNetworkSheetModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsStoreTest {

    private val chats = MutableStateFlow(emptyList<ChatSummary>())
    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = chats
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override fun messages(id: ChatId): Flow<List<ChatMessage>> = emptyFlow()
        override suspend fun sendText(chat: ChatId, text: String, replyTo: com.yet1other.bit.domain.chat.MessageKey?) = SendResult.Committed
        override suspend fun setReactions(key: com.yet1other.bit.domain.chat.MessageKey, emoji: List<String>) = true
        override suspend fun markRead(chat: com.yet1other.bit.domain.chat.ChatId) = Unit
        override suspend fun setTyping(chat: com.yet1other.bit.domain.chat.ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun deleteMessages(keys: List<com.yet1other.bit.domain.chat.MessageKey>, forEveryone: Boolean) = true
    }

    private val permission = MutableStateFlow(BluetoothPermission.Granted)
    private var answer = BluetoothPermission.Granted
    private var settingsOpened = 0
    private var locationOpened = 0
    private val bluetooth = object : BluetoothAccess {
        override val permission = this@ChatsStoreTest.permission
        override suspend fun request(): BluetoothPermission = answer.also { permission.value = it }
        override fun openSettings() {
            settingsOpened++
        }
        override fun openLocationSettings() {
            locationOpened++
        }
    }

    private val liveArea = MutableStateFlow(LiveArea(inArea = 4))
    private val live = object : LiveRepository {
        override val area: Flow<LiveArea> = liveArea
        override fun entries(): Flow<List<LiveEntry>> = emptyFlow()
        override suspend fun send(text: String, replyTo: MessageKey?) = LiveSendResult.OutOfArea
    }

    /** Null: the Saved row has not loaded, so the tests about private chats see only them. */
    private val savedSummary = MutableStateFlow<SavedSummary?>(null)
    private val saved = object : SavedMessagesRepository {
        override suspend fun chat() = ChatId(99)
        override val summary: Flow<SavedSummary> = savedSummary.filterNotNull()
        override suspend fun save(items: List<SavedItem>) = true
        override val eraseOnWipe: Flow<Boolean> = emptyFlow()
        override suspend fun setEraseOnWipe(erase: Boolean) = Unit
    }

    private val now = Instant.parse("2026-11-27T18:00:00Z") // a Friday
    private lateinit var store: ChatsStore

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store = ChatsStoreFactory(DefaultStoreFactory(), repository, bluetooth, live, saved).create()
    }

    @AfterTest
    fun tearDown() {
        store.dispose()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun model() = store.state.toModel(TimeZone.UTC, now)

    private fun rows() = model().sections.flatMap { it.rows }

    private fun summary(id: Long, code: String, text: String?, at: Instant = now, nearby: Boolean = true) =
        ChatSummary(
            ChatId(id),
            code,
            nearby,
            text?.let { LastMessage(it, mine = false, status = null, at = at) },
            lastActivity = at,
        )

    @Test
    fun rowsFollowTheRepositoryInOnePrivateSectionWithTheOwnStatusAndTime() {
        val at = Instant.parse("2026-11-27T14:04:00Z")
        chats.value = listOf(
            ChatSummary(ChatId(1), "3F2A", nearby = true, LastMessage("hi", mine = true, DeliveryStatus.Sent, at), at),
            ChatSummary(ChatId(2), "91C0", nearby = false, lastMessage = null, lastActivity = at),
        )

        val model = model()
        val rows = rows()

        assertEquals(listOf(ChatsComponent.SectionKind.Private), model.sections.map { it.kind })
        assertEquals(listOf("3F2A", "91C0"), rows.map { it.name })
        assertEquals(listOf("3", "9"), rows.map { it.initials })
        // The first fingerprint byte mod 8: 0x3F = 63 -> 7, 0x91 = 145 -> 1.
        assertEquals(listOf(7, 1), rows.map { it.colorIndex })
        assertEquals(listOf(ChatsComponent.Reach.Nearby, ChatsComponent.Reach.OutOfRange), rows.map { it.reach })
        assertEquals(
            ChatsComponent.Preview.Message("hi", mine = true, sender = null, status = ChatsComponent.Status.Sent),
            rows[0].preview,
        )
        assertEquals(ChatsComponent.Time.Today("14:04"), rows[0].time)
        assertNull(rows[1].preview)
        assertNull(model.empty)
    }

    @Test
    fun aMessageFromThePeerHasNoStatus() {
        chats.value = listOf(summary(1, "3F2A", "yo"))

        assertNull((rows().single().preview as ChatsComponent.Preview.Message).status)
    }

    @Test
    fun theTimeIsTheClockTodayTheWeekdayThisWeekAndTheDateBefore() {
        chats.value = listOf(
            summary(1, "3F2A", "a", at = Instant.parse("2026-11-27T09:05:00Z")),
            summary(2, "91C0", "b", at = Instant.parse("2026-11-23T10:00:00Z")),
            summary(3, "0A0B", "c", at = Instant.parse("2026-11-20T10:00:00Z")),
        )

        assertEquals(
            listOf(
                ChatsComponent.Time.Today("09:05"),
                ChatsComponent.Time.ThisWeek(DayOfWeek.MONDAY),
                ChatsComponent.Time.Earlier(LocalDate(2026, 11, 20)),
            ),
            rows().map { it.time },
        )
    }

    @Test
    fun searchFiltersByNameAndLastMessageIgnoringCase() {
        chats.value = listOf(
            summary(1, "3F2A", "See you at the north gate"),
            summary(2, "91C0", "Bring the power bank"),
            summary(3, "C0DE", null),
        )

        store.accept(ChatsStore.Intent.Search("3f2a"))
        assertEquals(listOf("3F2A"), rows().map { it.name })
        assertEquals("3f2a", model().query)

        store.accept(ChatsStore.Intent.Search("  POWER "))
        assertEquals(listOf("91C0"), rows().map { it.name })

        // "c0" is in two codes; the chat without a message matches by its name.
        store.accept(ChatsStore.Intent.Search("c0"))
        assertEquals(listOf("91C0", "C0DE"), rows().map { it.name })
        assertEquals(2, model().sections.single().count)
        assertNull(model().empty)

        store.accept(ChatsStore.Intent.Search(""))
        assertEquals(3, rows().size)
    }

    @Test
    fun aSearchThatFindsNothingSaysNoResultsAndNoChatsSaysNoChats() {
        assertEquals(ChatsComponent.Empty.NoChats, model().empty)
        assertEquals(emptyList(), model().sections)

        chats.value = listOf(summary(1, "3F2A", "hello"))
        store.accept(ChatsStore.Intent.Search("tent"))

        assertEquals(ChatsComponent.Empty.NoResults, model().empty)
        assertEquals(emptyList(), model().sections)
    }

    @Test
    fun theChipCountsNearbyPeersOnlyWhileBluetoothIsAllowed() {
        chats.value = listOf(
            summary(1, "3F2A", null, nearby = true),
            summary(2, "91C0", null, nearby = true),
            summary(3, "C0DE", null, nearby = false),
        )

        assertEquals(ChatsComponent.NetworkChip(ChatsComponent.Bluetooth.On, inArea = 2), model().network)
        assertEquals(2, store.state.toNetworkSheetModel().nearby)
        assertNull(store.state.toNetworkSheetModel().viaHops)

        permission.value = BluetoothPermission.Denied
        assertEquals(ChatsComponent.NetworkChip(ChatsComponent.Bluetooth.NotAllowed, inArea = null), model().network)

        permission.value = BluetoothPermission.LocationOff
        assertEquals(ChatsComponent.Bluetooth.LocationOff, model().network.bluetooth)
    }

    @Test
    fun theBluetoothButtonAsksThenOpensTheSystemPageThatFixesIt() {
        permission.value = BluetoothPermission.NotAsked
        answer = BluetoothPermission.Denied
        store.accept(ChatsStore.Intent.FixBluetooth)
        assertEquals(BluetoothPermission.Denied, store.state.permission)
        assertEquals(0, settingsOpened)

        store.accept(ChatsStore.Intent.FixBluetooth)
        assertEquals(1, settingsOpened)

        permission.value = BluetoothPermission.LocationOff
        store.accept(ChatsStore.Intent.FixBluetooth)
        assertEquals(1, locationOpened)
    }

    @Test
    fun aSectionTogglesBetweenCollapsedAndExpanded() {
        store.accept(ChatsStore.Intent.ToggleSection(ChatsComponent.SectionKind.Recent))
        assertEquals(setOf(ChatsComponent.SectionKind.Recent), store.state.collapsed)

        store.accept(ChatsStore.Intent.ToggleSection(ChatsComponent.SectionKind.Recent))
        assertEquals(emptySet(), store.state.collapsed)
    }

    @Test
    fun theLiveAreaRowFollowsTheAreaCount() {
        assertEquals(ChatsComponent.LiveArea(4), model().liveArea)

        liveArea.value = LiveArea(0)

        assertEquals(ChatsComponent.LiveArea(0), model().liveArea, "out of the area the row stays: the history is readable")
    }

    @Test
    fun savedMessagesComesFirstInOnThisPhoneAndStaysAboveTheNoChatsState() {
        savedSummary.value = SavedSummary(ChatId(99), lastText = "Gate code", lastActivity = Instant.parse("2026-11-27T09:12:00Z"))

        val model = model()
        val section = model.sections.single()
        assertEquals(ChatsComponent.SectionKind.OnThisPhone, section.kind)
        val row = section.rows.single()
        assertEquals(true, row.saved)
        assertEquals(ChatsComponent.Reach.OnThisPhone, row.reach)
        assertEquals(ChatsComponent.Preview.Message("Gate code", mine = true, sender = null, status = null), row.preview)
        assertEquals(ChatsComponent.Empty.NoChats, model.empty, "the onboarding stays under the Saved row")

        chats.value = listOf(summary(1, "3F2A", "hello"))
        assertEquals(
            listOf(ChatsComponent.SectionKind.OnThisPhone, ChatsComponent.SectionKind.Private),
            model().sections.map { it.kind },
        )
        assertNull(model().empty)
    }

    @Test
    fun aSearchKeepsSavedMessagesOnlyWhenItsNoteMatches() {
        savedSummary.value = SavedSummary(ChatId(99), lastText = "Tent pegs", lastActivity = now)
        chats.value = listOf(summary(1, "3F2A", "hello"))

        store.accept(ChatsStore.Intent.Search("tent"))
        assertEquals(listOf(ChatsComponent.SectionKind.OnThisPhone), model().sections.map { it.kind })
        assertNull(model().empty)

        store.accept(ChatsStore.Intent.Search("water"))
        assertEquals(emptyList(), model().sections)
        assertEquals(ChatsComponent.Empty.NoResults, model().empty)
    }
}
