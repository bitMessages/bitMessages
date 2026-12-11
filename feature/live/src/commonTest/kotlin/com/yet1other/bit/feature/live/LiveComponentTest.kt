package com.yet1other.bit.feature.live

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.live.LiveComponent.Menu
import com.yet1other.bit.feature.live.LiveComponent.Output
import com.yet1other.bit.feature.live.mapper.isolated
import com.yet1other.bit.feature.live.menu.message.DefaultMessageMenuComponentFactory
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent.Action
import com.yet1other.bit.feature.live.store.FakeLiveRepository
import com.yet1other.bit.feature.live.store.LiveStoreFactory
import com.yet1other.bit.feature.live.store.message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LiveComponentTest {

    private val repository = FakeLiveRepository()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private lateinit var component: LiveComponent

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository.entriesFlow.value = listOf(message("a", text = "power bank?"), message("b", author = null))
        val factory = DefaultLiveComponentFactory(
            LiveStoreFactory(DefaultStoreFactory(), repository),
            DefaultMessageMenuComponentFactory(),
        )
        component = factory(
            DefaultComponentContext(LifecycleRegistry().apply { resume() }, backHandler = back),
            outputs::add,
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun messageMenu() = assertIs<Menu.MessageActions>(component.menuSlot.value.child?.instance).component

    @Test
    fun aLongPressOpensReplyAndCopyAndReplyFillsTheComposer() {
        component.onMessageLongPressed(MessageKey("a"))
        val menu = messageMenu()
        assertEquals(listOf(Action.Reply, Action.Copy), menu.model.value.actions)
        assertEquals(isolated("Alex"), menu.model.value.from)

        menu.onActionClicked(Action.Reply)

        assertNull(component.menuSlot.value.child)
        assertEquals(MessageKey("a"), component.model.value.composer.replyTo?.message)
    }

    @Test
    fun anOwnMessageOpensTheMenuWithoutAnAuthor() {
        component.onMessageLongPressed(MessageKey("b"))

        assertNull(messageMenu().model.value.peer)
    }

    @Test
    fun aPickNotOfferedDoesNothing() {
        component.onMessageLongPressed(MessageKey("a"))

        messageMenu().onActionClicked(Action.Block)

        assertIs<Menu.MessageActions>(component.menuSlot.value.child?.instance, "still open")
    }

    @Test
    fun backClosesTheMenuFirst() {
        component.onMessageLongPressed(MessageKey("a"))

        assertTrue(back.back())
        assertNull(component.menuSlot.value.child)
    }

    @Test
    fun swipeRepliesAndCancelClears() {
        component.onSwipedToReply(MessageKey("a"))
        assertEquals(MessageKey("a"), component.model.value.composer.replyTo?.message)

        component.onReplyCancelled()
        assertNull(component.model.value.composer.replyTo)
    }

    @Test
    fun theBackButtonLeaves() {
        component.onBackClicked()

        assertEquals(listOf<Output>(Output.Back), outputs)
    }
}
