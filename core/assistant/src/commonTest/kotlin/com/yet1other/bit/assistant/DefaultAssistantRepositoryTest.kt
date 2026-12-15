package com.yet1other.bit.assistant

import com.yet1other.bit.assistant.engine.AssistantEngine
import com.yet1other.bit.assistant.engine.GenerationRequest
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.assistant.AssistantDao
import com.yet1other.bit.database.assistant.AssistantRow
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.ReplyEnd
import com.yet1other.bit.domain.assistant.ReplyTool
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class DefaultAssistantRepositoryTest {

    @Test
    fun askStoresTheQuestionAndTheWholeAnswer() = runTest {
        val engine = FakeEngine { flowOf(Answer.Writing("Hel"), Answer.Done("Hello")) }
        val repository = repository(engine)

        val answers = repository.ask("  Hi  ").toList()

        assertEquals(listOf(Answer.Writing("Hel"), Answer.Done("Hello")), answers)
        val messages = repository.messages().first()
        assertEquals(listOf(true to "Hi", false to "Hello"), messages.map { it.mine to it.text })
        assertEquals(BuiltInModel.GeminiNano, messages.last().model)
        assertEquals(ReplyEnd.Complete, messages.last().end)
        assertEquals(listOf("Hi"), engine.requests.single().turns.map { it.text })
    }

    @Test
    fun aNewChatLeavesEarlierTurnsOut() = runTest {
        val engine = FakeEngine { flowOf(Answer.Done("ok")) }
        val repository = repository(engine)

        repository.ask("first").toList()
        repository.newChat()
        repository.ask("second").toList()

        assertEquals(listOf("second"), engine.requests.last().turns.map { it.text })
    }

    @Test
    fun aFailedAnswerIsStoredAsFailedAndLeftOutOfTheNextContext() = runTest {
        var fail = true
        val engine = FakeEngine { if (fail) flowOf(Answer.Failed(AssistantError.Busy)) else flowOf(Answer.Done("ok")) }
        val repository = repository(engine)

        repository.ask("one").toList()
        fail = false
        repository.ask("two").toList()

        val failed = repository.messages().first()[1]
        assertEquals(ReplyEnd.Failed(AssistantError.Busy), failed.end)
        assertEquals(listOf("one", "two"), engine.requests.last().turns.map { it.text })
    }

    @Test
    fun stoppingKeepsWhatWasWritten() = runTest {
        val gate = CompletableDeferred<Unit>()
        val engine = FakeEngine {
            flow {
                emit(Answer.Writing("Half"))
                gate.await()
                emit(Answer.Done("Half and the rest"))
            }
        }
        val repository = repository(engine)

        val job = launch { repository.ask("tell me").collect {} }
        runCurrent()
        job.cancel()
        job.join()

        val reply = repository.messages().first().last()
        assertEquals("Half", reply.text)
        assertEquals(ReplyEnd.Stopped, reply.end)
    }

    @Test
    fun aToolRunsOnAReplyAndStoresItsResult() = runTest {
        val engine = FakeEngine { flowOf(Answer.Done("short")) }
        val repository = repository(engine)
        repository.ask("q").toList()
        val reply = repository.messages().first().last()

        repository.runTool(ReplyTool.MakeShorter, AssistantMessageId(reply.id.value)).toList()

        val result = repository.messages().first().last()
        assertEquals(ReplyTool.MakeShorter, result.tool)
        assertTrue(engine.requests.last().turns.single().text.contains("<text>"))
    }

    @Test
    fun settingsOnlyKeepWhatTheModelSupports() = runTest {
        val engine = FakeEngine(AnswerControls(temperature = true, topK = false, greedy = true)) { flowOf() }
        val repository = repository(engine)

        repository.setSettings(AnswerSettings(style = AnswerStyle.Creative, temperature = 9f, topK = 40, greedy = false))

        val settings = repository.settings.first()
        assertEquals(AnswerStyle.Creative, settings.style)
        assertEquals(AnswerSettings.MAX_TEMPERATURE, settings.temperature)
        assertNull(settings.topK)
    }

    @Test
    fun refreshShowsTheModelState() = runTest {
        val repository = repository(FakeEngine(state = ModelState.Preparing(inProgress = false, canStart = true)) { flowOf() })

        repository.refresh()

        assertEquals(ModelState.Preparing(inProgress = false, canStart = true), repository.state.first())
    }

    private fun repository(engine: AssistantEngine) = DefaultAssistantRepository(
        engine = engine,
        dao = FakeAssistantDao(),
        settingDao = FakeSettingDao(),
        wall = WallClock { 1_000L },
        language = object : PhoneLanguage {
            override fun englishName() = "Russian"

            override fun ownName() = "Русский"
        },
    )

    private class FakeEngine(
        override val controls: AnswerControls = AnswerControls(temperature = true, topK = true, greedy = false),
        private val state: ModelState = ModelState.Ready,
        private val answer: () -> Flow<Answer>,
    ) : AssistantEngine {
        val requests = mutableListOf<GenerationRequest>()

        override val model = BuiltInModel.GeminiNano

        override suspend fun state() = state

        override fun prepare(): Flow<ModelState> = flowOf(state)

        override fun generate(request: GenerationRequest): Flow<Answer> {
            requests += request
            return answer()
        }
    }

    private class FakeAssistantDao : AssistantDao {
        private val rows = MutableStateFlow(emptyList<AssistantRow>())

        override fun messages(): Flow<List<AssistantRow>> = rows

        override suspend fun message(id: Long): AssistantRow? = rows.value.firstOrNull { it.id == id }

        override suspend fun insert(
            mine: Boolean,
            body: String,
            model: String?,
            tool: String?,
            outcome: String?,
            newChat: Boolean,
            createdAtMs: Long,
        ): Long {
            val id = rows.value.size + 1L
            rows.value += AssistantRow(id, mine, body, model, tool, outcome, newChat, createdAtMs)
            return id
        }

        override suspend fun clear() {
            rows.value = emptyList()
        }
    }

    private class FakeSettingDao : SettingDao {
        private val values = MutableStateFlow(emptyMap<String, String>())

        override fun value(key: String): Flow<String?> = values.map { it[key] }

        override suspend fun put(key: String, value: String) {
            values.value += key to value
        }
    }
}
