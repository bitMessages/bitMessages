package com.yet1other.bit.feature.live.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAuthor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.domain.live.PeerKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** A fake [LiveRepository]: the test drives the area and the history; [send] waits for [result]. */
internal class FakeLiveRepository : LiveRepository {
    val areaFlow = MutableStateFlow(LiveArea(inArea = 3))
    val entriesFlow = MutableStateFlow(emptyList<LiveEntry>())
    var result = CompletableDeferred<LiveSendResult>()
    val sent = mutableListOf<Pair<String, MessageKey?>>()

    override val area: Flow<LiveArea> = areaFlow

    override fun entries(): Flow<List<LiveEntry>> = entriesFlow

    override suspend fun send(text: String, replyTo: MessageKey?): LiveSendResult {
        sent += text to replyTo
        return result.await()
    }
}

internal val ALEX = LiveAuthor(PeerKey("b71c00"), "Alex", colorIndex = 6, fingerprintSuffix = "B71C")

internal fun message(key: String, author: LiveAuthor? = ALEX, text: String = "hi", replyTo: String? = null) =
    LiveEntry.Message(MessageKey(key), Instant.fromEpochMilliseconds(0), author, text, replyTo?.let(::MessageKey))

@OptIn(ExperimentalCoroutinesApi::class)
class LiveStoreTest {

    private val repository = FakeLiveRepository()
    private lateinit var store: LiveStore

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store = LiveStoreFactory(DefaultStoreFactory(), repository).create()
    }

    @AfterTest
    fun tearDown() {
        store.dispose()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun theStoreFollowsTheAreaAndTheHistory() {
        repository.entriesFlow.value = listOf(message("a"))
        repository.areaFlow.value = LiveArea(7)

        assertEquals(7, store.state.inArea)
        assertEquals(listOf<LiveEntry>(message("a")), store.state.entries)
    }

    @Test
    fun theDraftStaysUntilSentThenClears() {
        store.accept(LiveStore.Intent.ChangeText(" hello "))
        assertTrue(store.state.canSend())

        store.accept(LiveStore.Intent.Send)
        assertEquals(" hello ", store.state.text, "not sent yet")
        assertFalse(store.state.canSend(), "one send at a time")

        repository.result.complete(LiveSendResult.Sent)
        assertEquals("", store.state.text)
        assertFalse(store.state.sending)
        assertEquals(listOf<Pair<String, MessageKey?>>(" hello " to null), repository.sent)
    }

    @Test
    fun aRefusedSendKeepsTheDraft() {
        store.accept(LiveStore.Intent.ChangeText("hello"))
        store.accept(LiveStore.Intent.Send)

        repository.result.complete(LiveSendResult.OutOfArea)

        assertEquals("hello", store.state.text)
        assertTrue(store.state.canSend())
        assertTrue(store.state.notSent, "the user is told")

        repository.result = CompletableDeferred()
        store.accept(LiveStore.Intent.Send)
        assertFalse(store.state.notSent, "a new try")
        repository.result.complete(LiveSendResult.OutOfArea)
        assertTrue(store.state.notSent)
        store.accept(LiveStore.Intent.ChangeText("hello!"))
        assertFalse(store.state.notSent, "an edit")
    }

    @Test
    fun notSentGivesWayToOutOfTheAreaWhenTheLastPeerLeavesTheCount() {
        store.accept(LiveStore.Intent.ChangeText("hello"))
        store.accept(LiveStore.Intent.Send)
        repository.result.complete(LiveSendResult.OutOfArea)

        repository.areaFlow.value = LiveArea(0)

        assertFalse(store.state.notSent, "the composer says that sending is off")
        assertEquals("hello", store.state.text)
    }

    @Test
    fun textTypedDuringTheSendStays() {
        store.accept(LiveStore.Intent.ChangeText("hello"))
        store.accept(LiveStore.Intent.Send)
        store.accept(LiveStore.Intent.ChangeText("hello again"))

        repository.result.complete(LiveSendResult.Sent)

        assertEquals("hello again", store.state.text)
    }

    @Test
    fun sendIsOffOutOfTheArea() {
        repository.areaFlow.value = LiveArea(0)
        store.accept(LiveStore.Intent.ChangeText("hello"))

        assertFalse(store.state.canSend())
        store.accept(LiveStore.Intent.Send)
        assertTrue(repository.sent.isEmpty())
    }

    @Test
    fun sendIsOffWhenEmptyOrOver500Bytes() {
        store.accept(LiveStore.Intent.ChangeText("   "))
        assertFalse(store.state.canSend())

        store.accept(LiveStore.Intent.ChangeText("a".repeat(500)))
        assertTrue(store.state.canSend(), "500 B fit")

        store.accept(LiveStore.Intent.ChangeText("я".repeat(251)))
        assertFalse(store.state.canSend(), "502 B do not")
        store.accept(LiveStore.Intent.Send)
        assertTrue(repository.sent.isEmpty())
    }

    @Test
    fun aReplyGoesWithTheTextAndClearsAfterTheSend() {
        repository.entriesFlow.value = listOf(message("a"))
        store.accept(LiveStore.Intent.Reply(MessageKey("a")))
        store.accept(LiveStore.Intent.ChangeText("yes"))

        store.accept(LiveStore.Intent.Send)
        repository.result.complete(LiveSendResult.Sent)

        assertEquals(listOf<Pair<String, MessageKey?>>("yes" to MessageKey("a")), repository.sent)
        assertNull(store.state.replyTo)
    }

    @Test
    fun onlyAMessageInTheHistoryCanBeRepliedTo() {
        repository.entriesFlow.value = listOf(LiveEntry.YouLeft(MessageKey("left"), Instant.fromEpochMilliseconds(0)))

        store.accept(LiveStore.Intent.Reply(MessageKey("left")))
        assertNull(store.state.replyTo, "an event")
        store.accept(LiveStore.Intent.Reply(MessageKey("gone")))
        assertNull(store.state.replyTo, "not in the history")
    }

    @Test
    fun aReplyToAMessageThatLeavesTheHistoryIsDropped() {
        repository.entriesFlow.value = listOf(message("a"))
        store.accept(LiveStore.Intent.Reply(MessageKey("a")))

        repository.entriesFlow.value = emptyList()

        assertNull(store.state.replyTo)
    }

    @Test
    fun cancelReply() {
        repository.entriesFlow.value = listOf(message("a"))
        store.accept(LiveStore.Intent.Reply(MessageKey("a")))

        store.accept(LiveStore.Intent.CancelReply)

        assertNull(store.state.replyTo)
    }
}
