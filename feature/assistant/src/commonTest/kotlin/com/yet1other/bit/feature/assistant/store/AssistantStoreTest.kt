package com.yet1other.bit.feature.assistant.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.AssistantMessage
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.AssistantRepository
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ChatTool
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.ReadScope
import com.yet1other.bit.domain.assistant.ReplyEnd
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.domain.assistant.UnavailableReason
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.feature.assistant.mapper.toModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

/** A fake [AssistantRepository]: the test drives the model state; [answer] is what the next ask writes. */
internal class FakeAssistantRepository : AssistantRepository {
    val stateFlow = MutableStateFlow<ModelState>(ModelState.Ready)
    val enabledFlow = MutableStateFlow(true)
    val settingsFlow = MutableStateFlow(AnswerSettings())
    val messagesFlow = MutableStateFlow(emptyList<AssistantMessage>())
    var answer: Flow<Answer> = flowOf(Answer.Writing("Hi"), Answer.Done("Hi there"))
    val asked = mutableListOf<String>()
    val tools = mutableListOf<Pair<ReplyTool, AssistantMessageId>>()
    var prepared = 0
    var cleared = 0

    override val model = BuiltInModel.GeminiNano
    override val controls = AnswerControls(temperature = true, topK = true, greedy = false)
    override val phoneLanguage = "Русский"
    override val state: Flow<ModelState> = stateFlow
    override suspend fun refresh() = Unit
    override suspend fun prepare() {
        prepared++
    }
    override val enabled: Flow<Boolean> = enabledFlow
    override suspend fun setEnabled(on: Boolean) {
        enabledFlow.value = on
    }
    override val settings: Flow<AnswerSettings> = settingsFlow
    override suspend fun setSettings(settings: AnswerSettings) {
        settingsFlow.value = settings
    }
    override val readScope: Flow<ReadScope> = MutableStateFlow(ReadScope.MessageAndBefore)
    override suspend fun setReadScope(scope: ReadScope) = Unit
    override fun messages(): Flow<List<AssistantMessage>> = messagesFlow
    override fun ask(text: String): Flow<Answer> {
        asked += text
        return answer
    }
    override fun runTool(tool: ReplyTool, on: AssistantMessageId): Flow<Answer> {
        tools += tool to on
        return answer
    }
    override fun runChatTool(tool: ChatTool, text: String, context: List<String>): Flow<Answer> = answer
    override suspend fun newChat() = Unit
    override suspend fun clear() {
        cleared++
    }
}

class AssistantStoreTest {

    private val repository = FakeAssistantRepository()
    private lateinit var store: AssistantStore

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store = AssistantStoreFactory(DefaultStoreFactory(), repository).create()
    }

    @AfterTest
    fun tearDown() {
        store.dispose()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun model() = store.state.toModel(TimeZone.UTC, null)

    @Test
    fun sendAsksAndClearsTheField() {
        store.accept(AssistantStore.Intent.ChangeText("  How far is Tbilisi?  "))
        assertTrue(model().canSend)

        store.accept(AssistantStore.Intent.Send)

        assertEquals(listOf("  How far is Tbilisi?  "), repository.asked)
        assertEquals("", store.state.text)
        assertNull(model().writing)
    }

    @Test
    fun stopEndsTheAnswerAndSendWorksAgain() {
        repository.answer = flow {
            emit(Answer.Writing("Half"))
            awaitCancellation()
        }
        store.accept(AssistantStore.Intent.ChangeText("q"))
        store.accept(AssistantStore.Intent.Send)
        assertTrue(model().answering)
        assertEquals("Half", model().writing?.text)

        store.accept(AssistantStore.Intent.Stop)

        assertFalse(model().answering)
        store.accept(AssistantStore.Intent.ChangeText("again"))
        assertTrue(model().canSend)
    }

    @Test
    fun noSendWhileTheModelIsNotReadyOrTurnedOff() {
        store.accept(AssistantStore.Intent.ChangeText("q"))
        repository.stateFlow.value = ModelState.Unavailable(UnavailableReason.NotOnThisPhone)
        assertFalse(model().canSend)
        assertEquals(Status.Unavailable(UnavailableReason.NotOnThisPhone), model().status)

        repository.stateFlow.value = ModelState.Ready
        repository.enabledFlow.value = false
        store.accept(AssistantStore.Intent.Send)

        assertEquals(Status.Off, model().status)
        assertTrue(repository.asked.isEmpty())
    }

    @Test
    fun retryAsksTheLastQuestionAfterAFailedAnswer() {
        val at = Instant.fromEpochMilliseconds(0)
        repository.messagesFlow.value = listOf(
            AssistantMessage(AssistantMessageId(1), true, "Where is water?", at, null, null, ReplyEnd.Complete),
            AssistantMessage(AssistantMessageId(2), false, "", at, BuiltInModel.GeminiNano, null, ReplyEnd.Failed(AssistantError.Busy)),
        )

        store.accept(AssistantStore.Intent.Retry)

        assertEquals(listOf("Where is water?"), repository.asked)
    }

    @Test
    fun aToolRunsOnTheReply() {
        store.accept(AssistantStore.Intent.RunTool(ReplyTool.Translate, AssistantMessageId(7)))

        assertEquals(listOf(ReplyTool.Translate to AssistantMessageId(7)), repository.tools)
    }

    @Test
    fun clearAndPrepareReachTheRepository() {
        store.accept(AssistantStore.Intent.Prepare)
        store.accept(AssistantStore.Intent.Clear)

        assertEquals(1, repository.prepared)
        assertEquals(1, repository.cleared)
    }
}
