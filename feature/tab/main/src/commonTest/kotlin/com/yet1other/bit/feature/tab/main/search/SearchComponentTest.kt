package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.main.search.store.SearchStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class SearchComponentTest {

    private val rows = MutableStateFlow(emptyList<ChatSummary>())
    private val repository =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = rows

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.Committed

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Committed

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.Committed(0)

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        }

    private val savedMessages =
        object : SavedMessagesRepository {
            override suspend fun chat() = ChatId(99)

            override val summary: Flow<SavedSummary> = emptyFlow()

            override suspend fun save(items: List<SavedItem>) = true

            override val eraseOnWipe: Flow<Boolean> = flowOf(true)

            override suspend fun setEraseOnWipe(erase: Boolean) = Unit
        }

    private val back = BackDispatcher()
    private val outputs = mutableListOf<SearchComponent.Output>()
    private val recents = InMemoryRecentSearches()

    private fun search(
        origin: SearchComponent.Origin = SearchComponent.Origin.People,
        stateKeeper: StateKeeperDispatcher = StateKeeperDispatcher(),
    ): SearchComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        return DefaultSearchComponentFactory(SearchStoreFactory(DefaultStoreFactory(), repository, savedMessages))(
            componentContext = DefaultComponentContext(lifecycle, stateKeeper = stateKeeper, backHandler = back),
            origin = origin,
            recents = recents,
            onOutput = { outputs += it },
        )
    }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun theQueryIsNotKeptInSavedStateOnlyThatSearchIsOpen() {
        val saving = StateKeeperDispatcher()
        val search = search(stateKeeper = saving)
        search.onOpen()
        search.onQueryChanged("private name")

        val restored = search(stateKeeper = StateKeeperDispatcher(saving.save()))

        assertTrue(restored.model.value.active)
        assertEquals("", restored.model.value.query)
    }

    @Test
    fun aFoundInvitationSaysThatItIsOne() {
        val group =
            GroupSummary(
                "Camp B",
                members = 3,
                invited = 1,
                reachable = 0,
                membership = GroupMembership.Invited,
                avatar = Avatar.Letter(3),
            )
        rows.value =
            listOf(
                ChatSummary(
                    ChatId(5),
                    "",
                    nearby = false,
                    lastMessage = null,
                    lastActivity = Instant.fromEpochSeconds(0),
                    group = group,
                ),
            )
        val search = search(SearchComponent.Origin.Chats)
        search.onOpen()
        search.onResultClicked(ChatId(5))
        search.onResultClicked(ChatId(6))
        assertEquals(
            listOf<SearchComponent.Output>(
                SearchComponent.Output.OpenChat(ChatId(5), invited = true),
                SearchComponent.Output.OpenChat(ChatId(6)),
            ),
            outputs,
        )
    }

    /** The shape saved before the query was dropped from saved state (key "search"). */
    @Serializable private data class SavedWithQuery(val active: Boolean, val query: String)

    @Test
    fun stateSavedWithAQueryByAnEarlierBuildIsIgnoredNotACrash() {
        val earlier = StateKeeperDispatcher()
        earlier.register("search", SavedWithQuery.serializer()) {
            SavedWithQuery(active = true, query = "private name")
        }

        // Through JSON, as the platform stores it, so the entry is decoded and not handed back as the same object.
        val stored = Json.encodeToString(SerializableContainer.serializer(), earlier.save())
        val restored =
            search(
                stateKeeper = StateKeeperDispatcher(Json.decodeFromString(SerializableContainer.serializer(), stored)),
            )

        assertFalse(restored.model.value.active)
        assertEquals("", restored.model.value.query)
    }

    @Test
    fun backIsLeftToTheTabWhileSearchIsClosed() {
        search()

        assertFalse(back.back())
    }

    @Test
    fun theBackGestureRunsTheBarBackwardsAndCancelSpringsBack() {
        val search = search()
        search.onOpen()

        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.4f))
        assertEquals(0.4f, search.backProgress.value)

        back.cancelPredictiveBack()
        assertEquals(0f, search.backProgress.value)
        assertTrue(search.model.value.active)
    }

    /** PR #7 review, minor 7: letting go folds the bar on from where the finger was, not from full width. */
    @Test
    fun aFinishedBackGestureKeepsItsProgressUntilSearchOpensAgain() {
        val search = search()
        search.onOpen()

        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.6f))
        assertTrue(back.back())

        assertFalse(search.model.value.active)
        assertEquals(0.6f, search.backProgress.value)

        search.onOpen()
        assertEquals(0f, search.backProgress.value)
        assertTrue(search.model.value.active)
    }

    @Test
    fun systemBackClosesAnOpenSearchAndDropsTheQuery() {
        val search = search()
        search.onOpen()
        search.onQueryChanged("sa")

        assertTrue(back.back())

        assertFalse(search.model.value.active)
        assertEquals("", search.model.value.query)
        assertFalse(back.back(), "closed again, so the next back is the tab's")
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun openingAResultKeepsTheTypedQueryInRecent() {
        val search = search()
        search.onOpen()
        search.onQueryChanged("sa")

        search.onResultClicked(ChatId(3))

        assertEquals(listOf("sa"), recents.items.value)
        assertEquals(listOf<SearchComponent.Output>(SearchComponent.Output.OpenPerson(ChatId(3))), outputs)
    }

    @Test
    fun aResultFromChatsOpensTheChat() {
        val search = search(SearchComponent.Origin.Chats)
        search.onOpen()

        search.onResultClicked(ChatId(1))

        assertEquals(listOf<SearchComponent.Output>(SearchComponent.Output.OpenChat(ChatId(1))), outputs)
        assertEquals(emptyList(), recents.items.value, "nothing typed, nothing saved")
    }
}
