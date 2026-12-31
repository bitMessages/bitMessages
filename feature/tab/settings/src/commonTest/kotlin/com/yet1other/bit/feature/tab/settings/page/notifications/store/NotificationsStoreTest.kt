package com.yet1other.bit.feature.tab.settings.page.notifications.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.feature.tab.settings.FakeChats
import com.yet1other.bit.feature.tab.settings.FakeNotificationAccess
import com.yet1other.bit.feature.tab.settings.FakeNotificationSettings
import com.yet1other.bit.feature.tab.settings.chatWith
import com.yet1other.bit.feature.tab.settings.page.notifications.mapper.toModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsStoreTest {

    private val settings = FakeNotificationSettings()
    private val chats = FakeChats(chatWith(1, "Alex", muted = true), chatWith(2, "Sam"))

    private fun store(access: FakeNotificationAccess = FakeNotificationAccess()) =
        NotificationsStoreFactory(DefaultStoreFactory(), settings, access, chats).create()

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
    fun messagesStartOnAndTheLockScreenTextStartsOff() {
        val model = store().state.toModel(controlsLockScreenText = true)

        assertTrue(model.allowed)
        assertTrue(model.messages)
        assertEquals(false, model.textOnLockScreen)
    }

    @Test
    fun theSwitchesWriteTheStoredSettings() {
        val store = store()

        store.accept(NotificationsStore.Intent.ToggleMessages)
        store.accept(NotificationsStore.Intent.ToggleTextOnLockScreen)

        assertFalse(settings.messages.value)
        assertTrue(settings.textOnLockScreen.value)
        assertFalse(store.state.messages)
        assertTrue(store.state.textOnLockScreen)

        store.accept(NotificationsStore.Intent.ToggleMessages)
        assertTrue(settings.messages.value)
    }

    @Test
    fun onIPhoneTheSystemDecidesAboutTheLockScreen() {
        assertNull(store().state.toModel(controlsLockScreenText = false).textOnLockScreen)
    }

    @Test
    fun theMutedChatsAreCounted() = runTest {
        val store = store()
        assertEquals(1, store.state.toModel(controlsLockScreenText = true).muted)

        chats.setMuted(setOf(ChatId(1), ChatId(2)), on = true)

        assertEquals(2, store.state.toModel(controlsLockScreenText = true).muted)
    }

    @Test
    fun allowAsksAndTheRowGoesOnceGranted() {
        val access = FakeNotificationAccess(NotificationPermission.NotAsked, answer = NotificationPermission.Granted)
        val store = store(access)
        assertFalse(store.state.toModel(controlsLockScreenText = true).allowed)

        store.accept(NotificationsStore.Intent.Allow)

        assertEquals(1, access.requests)
        assertEquals(0, access.settingsOpened)
        assertTrue(store.state.toModel(controlsLockScreenText = true).allowed)
    }

    @Test
    fun aRefusalGivenJustNowDoesNotOpenTheSystemSettings() {
        val access = FakeNotificationAccess(NotificationPermission.NotAsked, answer = NotificationPermission.Denied)
        val store = store(access)

        store.accept(NotificationsStore.Intent.Allow)
        assertEquals(0, access.settingsOpened)

        store.accept(NotificationsStore.Intent.Allow)
        assertEquals(1, access.settingsOpened)
    }

    @Test
    fun theStateFollowsAChangeMadeInTheSystemSettings() {
        val access = FakeNotificationAccess()
        val store = store(access)

        access.permission.value = NotificationPermission.Denied

        assertFalse(store.state.toModel(controlsLockScreenText = true).allowed)
    }

    @Test
    fun aSwitchThePhoneCannotStoreGoesBackAndSaysNotSaved() {
        settings.full = true
        val store = store()
        val before = store.state
        val labels = mutableListOf<NotificationsStore.Label>()
        store.labels.onEach { labels += it }.launchIn(TestScope(UnconfinedTestDispatcher()))

        store.accept(NotificationsStore.Intent.ToggleMessages)
        store.accept(NotificationsStore.Intent.ToggleTextOnLockScreen)

        assertEquals(List<NotificationsStore.Label>(2) { NotificationsStore.Label.NotSaved }, labels)
        assertEquals(before, store.state)
    }
}
