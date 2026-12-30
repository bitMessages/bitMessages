package com.yet1other.bit.feature.tab.settings.page.notifications.muted

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.FakeChats
import com.yet1other.bit.feature.tab.settings.FakeNotificationAccess
import com.yet1other.bit.feature.tab.settings.FakeNotificationSettings
import com.yet1other.bit.feature.tab.settings.chatWith
import com.yet1other.bit.feature.tab.settings.page.notifications.DefaultNotificationsComponentFactory
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStoreFactory
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class MutedChatsComponentTest {
    private val main = UnconfinedTestDispatcher()
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val group =
        chatWith(3, "")
            .copy(
                peer = null,
                muted = true,
                group =
                    GroupSummary(
                        "Market square",
                        members = 4,
                        invited = 0,
                        reachable = 0,
                        GroupMembership.Member,
                        Avatar.Shape(1, 2),
                    ),
            )
    /** Nobody wrote to Alex yet, so Chats has no row of them. */
    private val chats =
        FakeChats(chatWith(1, "Alex", muted = true), chatWith(2, "Sam"), group, withoutMessage = setOf(ChatId(1)))

    private fun page(): NotificationsComponent {
        lifecycle.resume()
        return DefaultNotificationsComponentFactory(
            NotificationsStoreFactory(
                DefaultStoreFactory(),
                FakeNotificationSettings(),
                FakeNotificationAccess(),
                chats,
            ),
            DefaultMutedChatsComponentFactory(MutedChatsStoreFactory(DefaultStoreFactory(), chats)),
            FakeNotificationAccess(),
        )(DefaultComponentContext(lifecycle, backHandler = back)) {}
    }

    private fun NotificationsComponent.muted(): MutedChatsComponent {
        onMutedChatsClicked()
        return assertNotNull(pageSlot.value.child?.instance)
    }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun peopleAndGroupsAreOnTheListAlsoWithoutAMessage() =
        runTest(main) {
            val page = page()
            assertEquals(2, page.model.value.muted)
            val titles = page.muted().model.value.chats?.map { it.title }

            assertEquals(listOf(ChatTitle.Person(PeerName("Alex", "0001")), ChatTitle.Group("Market square")), titles)
        }

    @Test
    fun anUnmutedChatLeavesTheListAndThePageSaysWho() =
        runTest(main) {
            val page = page()
            val list = page.muted()
            val notices = mutableListOf<Notice>()
            backgroundScope.launch { list.notices.collect { notices += it } }

            list.onUnmuteClicked(ChatId(1))

            assertEquals(listOf(ChatId(3)), list.model.value.chats?.map { it.chat })
            assertEquals(1, page.model.value.muted)
            assertEquals(listOf<Notice>(Notice.Unmuted(ChatTitle.Person(PeerName("Alex", "0001")))), notices)
        }

    @Test
    fun aSecondTapDoesNotUnmuteTheChatThatTookThePlaceOfTheFirst() =
        runTest(main) {
            val list = page().muted()

            list.onUnmuteClicked(ChatId(1))
            list.onUnmuteClicked(ChatId(3))
            assertEquals(listOf(ChatId(3)), list.model.value.chats?.map { it.chat })

            advanceTimeBy(501)
            list.onUnmuteClicked(ChatId(3))
            assertEquals(emptyList(), list.model.value.chats)
        }

    @Test
    fun anUnmuteThatWasNotStoredKeepsTheRowAndSaysSo() =
        runTest(main) {
            chats.full = true
            val list = page().muted()
            val notices = mutableListOf<Notice>()
            backgroundScope.launch { list.notices.collect { notices += it } }

            list.onUnmuteClicked(ChatId(1))

            assertEquals(listOf<Notice>(Notice.NotSaved), notices)
            assertEquals(2, list.model.value.chats?.size)
        }

    @Test
    fun backClosesTheListAndNotThePage() =
        runTest(main) {
            val page = page()
            page.muted()

            assertTrue(back.back())
            assertNull(page.pageSlot.value.child)
            assertFalse(back.back())
        }
}
