package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.feature.tab.main.search.store.SearchStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchComponentTest {

    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = flowOf(emptyList())
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override fun messages(id: ChatId): Flow<List<ChatMessage>> = emptyFlow()
        override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.Committed
        override suspend fun setReactions(key: MessageKey, emoji: List<String>) = true
        override suspend fun deleteMessages(keys: List<MessageKey>, forEveryone: Boolean) = true
        override suspend fun markRead(chat: ChatId) = Unit
        override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit
    }

    private val back = BackDispatcher()
    private val outputs = mutableListOf<SearchComponent.Output>()
    private val recents = InMemoryRecentSearches()

    private fun search(origin: SearchComponent.Origin = SearchComponent.Origin.People): SearchComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        return DefaultSearchComponentFactory(SearchStoreFactory(DefaultStoreFactory(), repository))(
            componentContext = DefaultComponentContext(lifecycle, backHandler = back),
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
