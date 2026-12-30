package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.stop
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.TestAppGraph
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.messaging.runtime.DefaultMessaging
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.WriteResult
import dev.zacsweers.metro.createGraphFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * A message for a chat that is open but out of sight stays unread, and its sender hears nothing until the user sees it.
 * Two whole apps, each from its own graph (component tree, stores, repositories, database, messaging, mesh, sessions),
 * over a simulated air. Real time: the graph brings its own dispatchers.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
class ChatOutOfSightTest {

    private val main = newSingleThreadContext("main")
    private val airThread = newSingleThreadContext("air")
    private val airScope = CoroutineScope(SupervisorJob() + airThread)

    /** No delay in the air: it keeps the order of the segments by whole milliseconds, too coarse for real time. */
    private val air =
        SimAir(airScope, seed = 1, now = { System.nanoTime() / 1_000_000 }).apply {
            impairment = Impairment(delayMs = 0..0)
        }

    private val lifecycle = LifecycleRegistry()
    private lateinit var me: AppGraph
    private lateinit var peer: TestAppGraph
    private lateinit var tabs: TabComponent
    private var chat = ChatId(0)

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        // The mesh of a graph goes on after the test: no screen may still listen to it once there is no main thread.
        runBlocking { onMain { lifecycle.destroy() } }
        airScope.cancel()
        // Not reset: what the screens cancelled ends on it a moment later, and would fail a later test without it.
        Dispatchers.setMain(Dispatchers.Unconfined)
        isAssertOnMainThreadEnabled = true
        main.close()
        airThread.close()
    }

    @Test
    fun aChatUnderAnotherTabIsNotReadUntilItsTabIsBack() = withOpenChat {
        onMain { tabs.openPeople() }
        receiveUnseen("two")

        onMain { tabs.openChats() }
        assertReadOnce("two")
    }

    @Test
    fun aChatInTheBackgroundIsNotReadUntilTheAppIsBack() = withOpenChat {
        onMain { lifecycle.stop() }
        receiveUnseen("two")

        onMain { lifecycle.resume() }
        assertReadOnce("two")
    }

    @Test
    fun theAppInFrontAgainOnAnotherTabReadsNothing() = withOpenChat {
        onMain { tabs.openPeople() }
        onMain { lifecycle.stop() }
        receiveUnseen("two")

        onMain { lifecycle.resume() }
        assertStillUnseen()

        onMain { tabs.openChats() }
        assertReadOnce("two")
    }

    /** The chat with the peer is on screen, and its first message was read there: receipts do go out. */
    private fun withOpenChat(test: suspend () -> Unit) = runBlocking {
        me = phone("me")
        peer = phone("peer")
        chat = me.awaitRow { it.nearby }.id
        val root = onMain { me.rootComponentFactory(DefaultComponentContext(lifecycle), startLink = null) }
        onMain { lifecycle.resume() }
        tabs =
            await("the tabs") { onMain { (root.stack.value.active.instance as? RootComponent.Child.Tab)?.component } }
        onMain { tabs.openChat(chat) }
        onMain { showEveryLine() }

        send("one")
        await("the first receipt") { statusAtThePeer("one").takeIf { it == DeliveryStatus.Read } }
        assertEquals(0, me.awaitRow { true }.unread)
        assertEquals(1, receiptsSent())
        test()
    }

    /**
     * What the chat's list does on a screen that holds all of it. It goes on while the chat is out of sight: only the
     * component knows that.
     */
    private fun showEveryLine() {
        val chats = assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance).component
        val screen = assertNotNull(chats.panels.value.details).instance.component
        val scope = CoroutineScope(Dispatchers.Main)
        screen.model.subscribe {
            scope.launch {
                val model = screen.model.value
                val lines = model.items.filterIsInstance<ChatComponent.Item.Message>()
                val place = model.place
                if (place != null) screen.onListPlaced(place.move)
                else if (lines.isNotEmpty()) screen.onRowsShown(lines.first().id, lines.last().id)
            }
        }
    }

    /** The peer writes [text]: it arrives here, and nobody has seen it. */
    private suspend fun receiveUnseen(text: String) {
        send(text)
        me.awaitRow { it.lastMessage?.text == text }
        await("the delivery") {
            statusAtThePeer(text).takeIf { it == DeliveryStatus.Delivered || it == DeliveryStatus.Read }
        }
        assertStillUnseen()
        assertEquals(DeliveryStatus.Delivered, statusAtThePeer(text))
    }

    private suspend fun assertStillUnseen() {
        delay(SETTLE_MS)
        assertEquals(1, me.awaitRow { true }.unread)
        assertEquals(1, receiptsSent(), "a receipt went out for a chat nobody looks at")
        assertEquals(1, receiptsAtThePeer())
    }

    private suspend fun assertReadOnce(text: String) {
        await("the receipt") { statusAtThePeer(text).takeIf { it == DeliveryStatus.Read } }
        delay(SETTLE_MS)
        assertEquals(0, me.awaitRow { true }.unread)
        assertEquals(2, receiptsSent())
        assertEquals(2, receiptsAtThePeer())
    }

    /** An app after onboarding, with its mesh running. */
    private suspend fun phone(name: String): TestAppGraph {
        val radio = withContext(airThread) { air.radio(name) }
        val graph = createGraphFactory<TestAppGraph.Factory>().create(OnAirThread(radio))
        graph.identityRepository.state.first { it == IdentityState.NeedsOnboarding }
        graph.identityRepository.prepare()
        check(graph.identityRepository.finish(name, avatar = null))
        return graph
    }

    private suspend fun send(text: String) =
        assertEquals<SendResult>(SendResult.Committed, peer.chatRepository.sendText(peer.awaitRow { true }.id, text))

    private suspend fun statusAtThePeer(text: String): DeliveryStatus? =
        peer.chatHistory
            .history(peer.awaitRow { true }.id, HistoryPlace.Newest)
            .window
            .first()
            .entries
            .filterIsInstance<ChatMessage>()
            .first { it.text == text }
            .status

    /** Read marks that left for the peer, alone or on a delivery ack. */
    private fun receiptsSent(): Long = inbox(me).let { it.readsSent + it.readMarksOnAcks }

    private fun receiptsAtThePeer(): Long = inbox(peer).readMarksReceived

    private fun inbox(app: AppGraph) = (app.messaging as DefaultMessaging).diagnostics().inbox

    /** The row of the one private chat, once [accept] takes it. */
    private suspend fun AppGraph.awaitRow(accept: (ChatSummary) -> Boolean): ChatSummary =
        await("a chat row") { chatRepository.chats().first().singleOrNull { it.peerCode.isNotEmpty() && accept(it) } }

    private suspend fun <T> onMain(block: suspend () -> T): T = withContext(Dispatchers.Main) { block() }

    private suspend fun <T : Any> await(what: String, read: suspend () -> T?): T =
        try {
            withTimeout(TIMEOUT_MS) {
                var value = read()
                while (value == null) {
                    delay(POLL_MS)
                    value = read()
                }
                value
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("waited in vain for $what", e)
        }

    /** The simulated air is made for one thread; the graph calls its radio from several. */
    private inner class OnAirThread(private val radio: BleRadio) : BleRadio {
        override val events = radio.events

        override fun startScan() = post { startScan() }

        override fun stopScan() = post { stopScan() }

        override fun startAdvertising() = post { startAdvertising() }

        override fun stopAdvertising() = post { stopAdvertising() }

        override fun connect(ref: RadioDeviceRef.Remote) = post { connect(ref) }

        override fun disconnect(ref: RadioDeviceRef) = post { disconnect(ref) }

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult =
            withContext(airThread) { radio.write(ref, segment) }

        private fun post(call: BleRadio.() -> Unit) {
            airScope.launch { radio.call() }
        }
    }

    private companion object {
        /** A receipt waits 400 ms for an ack to ride on. */
        const val SETTLE_MS = 1_500L
        const val TIMEOUT_MS = 30_000L
        const val POLL_MS = 20L
    }
}
