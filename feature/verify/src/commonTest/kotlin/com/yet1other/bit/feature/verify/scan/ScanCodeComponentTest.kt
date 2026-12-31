package com.yet1other.bit.feature.verify.scan

import app.cash.turbine.test
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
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
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.verify.VerificationRepository
import com.yet1other.bit.domain.verify.model.CheckCode
import com.yet1other.bit.domain.verify.model.MyCode
import com.yet1other.bit.domain.verify.model.SafetyNumber
import com.yet1other.bit.domain.verify.model.ScanStep
import com.yet1other.bit.domain.verify.model.VerifiedPeer
import com.yet1other.bit.domain.verify.model.VerifyRequest
import com.yet1other.bit.feature.verify.main.PreviewConfirmCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.AfterVerified
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Output
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Step
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStoreFactory
import com.yet1other.bit.feature.verify.toVerify
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ScanCodeComponentTest {

    private val sam = PreviewConfirmCodeComponent.SAM
    private var steps = Channel<ScanStep>(Channel.UNLIMITED)
    private val scanned = mutableListOf<Pair<String, PeerId?>>()
    private var waiting = 0

    private val verification =
        object : VerificationRepository {
            override val myCode: Flow<MyCode> = emptyFlow()

            override fun scan(text: String, expected: PeerId?): Flow<ScanStep> = flow {
                scanned += text to expected
                waiting++
                try {
                    do {
                        val step = steps.receive()
                        emit(step)
                    } while (step !is ScanStep.Over)
                } finally {
                    waiting--
                }
            }

            override val request: Flow<VerifyRequest?> = emptyFlow()

            override suspend fun answer(request: VerifyRequest, match: Boolean): Boolean = false

            override fun safetyNumber(peer: PeerId): Flow<SafetyNumber?> = emptyFlow()

            override suspend fun confirmSafetyNumber(peer: PeerId): Boolean = false

            override suspend fun unverify(peer: PeerId): Boolean = false

            override val verified: Flow<List<VerifiedPeer>> = emptyFlow()
        }

    private var chatOf: suspend (PeerId) -> ChatId? = { ChatId(7) }
    private val chats =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = emptyFlow()

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun privateChat(peer: PeerId): ChatId? = chatOf(peer)

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = error("not here")

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
                error("not here")

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult =
                error("not here")

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<MessageKey>,
                forEveryone: Boolean,
            ): DeleteMessagesResult = error("not here")

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit
        }

    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun step(after: AfterVerified = AfterVerified.OpenChat) =
        DefaultScanCodeComponentFactory(ScanCodeStoreFactory(DefaultStoreFactory(), verification, chats))(
            DefaultComponentContext(lifecycle),
            after,
        ) {
            outputs += it
        }

    private fun ScanCodeComponent.now() = model.value.step

    @Test
    fun theCameraSaysWhatItIs() {
        val component = step()
        assertEquals(Step.Scan(Camera.Asking), component.now())
        for (camera in listOf(Camera.Refused, Camera.Missing, Camera.Failed, Camera.Allowed)) {
            component.onCameraChanged(camera)
            assertEquals(Step.Scan(camera), component.now())
        }
    }

    @Test
    fun onlyOneCodeIsTakenAndNobodyIsExpected() {
        val component = step()
        component.onCodeScanned("one")
        component.onCodeScanned("two")
        assertEquals(listOf<Pair<String, PeerId?>>("one" to null), scanned)
        assertEquals(Step.Waiting(null), component.now())
        assertNull(component.model.value.peer)
    }

    @Test
    fun bothVerifiedOpensTheChat() {
        val component = step()
        component.onCodeScanned("code")
        steps.trySend(ScanStep.Waiting(sam, CheckCode(listOf("A7F3", "09C2"))))
        assertEquals(Step.Waiting(listOf("A7F3", "09C2")), component.now())
        assertEquals(sam.toVerify(), component.model.value.peer)
        assertEquals(emptyList(), outputs)
        steps.trySend(ScanStep.Verified(sam))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(7))), outputs)
    }

    /** They are verified all the same. */
    @Test
    fun aChatThatDoesNotOpenSaysThatBothAreVerified() {
        for (chat in
            listOf<suspend (PeerId) -> ChatId?>({ null }, { throw NotStoredException(IllegalStateException()) })) {
            chatOf = chat
            val component = step()
            component.onCodeScanned("code")
            steps.trySend(ScanStep.Verified(sam))
            assertEquals(
                ScanCodeComponent.Model(sam.toVerify(), Step.Result(ScanResult.Verified)),
                component.model.value,
            )
        }
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun theResultStaysUntilMessage() =
        runTest(UnconfinedTestDispatcher()) {
            val component = step(AfterVerified.ShowResult)
            component.onMessageClicked()
            component.onCodeScanned("code")
            steps.trySend(ScanStep.Verified(sam))
            assertEquals(
                ScanCodeComponent.Model(sam.toVerify(), Step.Result(ScanResult.Verified)),
                component.model.value,
            )
            assertEquals(emptyList(), outputs)

            component.notSaved.test {
                chatOf = { throw NotStoredException(IllegalStateException()) }
                component.onMessageClicked()
                awaitItem()
                assertEquals(emptyList(), outputs)
            }
            chatOf = { ChatId(7) }
            component.onMessageClicked()
            assertEquals(listOf<Output>(Output.OpenChat(ChatId(7))), outputs)
        }

    @Test
    fun messageTappedTwiceOpensTheChatOnce() {
        val stored = CompletableDeferred<ChatId>()
        chatOf = { stored.await() }
        val component = step(AfterVerified.ShowResult)
        component.onCodeScanned("code")
        steps.trySend(ScanStep.Verified(sam))

        component.onMessageClicked()
        component.onMessageClicked()
        stored.complete(ChatId(7))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(7))), outputs)

        // Back from the chat.
        component.onMessageClicked()
        assertEquals(2, outputs.size)
    }

    @Test
    fun aDifferentCodeOpensNoChat() {
        val component = step()
        component.onCodeScanned("code")
        steps.trySend(ScanStep.SawDifferentCode(sam))
        assertEquals(
            ScanCodeComponent.Model(sam.toVerify(), Step.Result(ScanResult.TheySawDifferentCode)),
            component.model.value,
        )
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun eachFailureHasItsOwnResultAndTryAgainGoesToTheCamera() {
        val component = step()
        component.onCameraChanged(Camera.Allowed)
        val results =
            ScanStep.Failed.entries.map { failed ->
                component.onCodeScanned("code")
                steps.trySend(failed)
                val result = (component.now() as Step.Result).result
                component.onCodeScanned("while the result is shown")
                component.onTryAgainClicked()
                assertEquals(ScanCodeComponent.Model(peer = null, Step.Scan(Camera.Allowed)), component.model.value)
                result
            }
        assertEquals(ScanStep.Failed.entries.map { it.name }, results.map { it.name })
        assertEquals(ScanStep.Failed.entries.size, scanned.size)
    }

    @Test
    fun theNameStaysWhenTheOtherPersonDoesNotAnswer() {
        val component = step()
        component.onCodeScanned("code")
        steps.trySend(ScanStep.Waiting(sam, CheckCode(listOf("A7F3", "09C2"))))
        steps.trySend(ScanStep.Failed.NoAnswer)
        assertEquals(ScanCodeComponent.Model(sam.toVerify(), Step.Result(ScanResult.NoAnswer)), component.model.value)
    }

    @Test
    fun leavingEndsTheWaitAndALateAnswerOpensNothing() {
        val component = step()
        component.onCodeScanned("code")
        assertEquals(1, waiting)
        component.onBackClicked()
        assertEquals(listOf<Output>(Output.Back), outputs)
        lifecycle.destroy()
        assertEquals(0, waiting)
        steps.trySend(ScanStep.Verified(sam))
        component.onCodeScanned("from the camera that is still going away")
        assertEquals(1, scanned.size)
        assertEquals(listOf<Output>(Output.Back), outputs)
    }
}
