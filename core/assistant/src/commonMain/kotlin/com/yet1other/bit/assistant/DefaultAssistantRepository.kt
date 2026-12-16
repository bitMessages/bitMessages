package com.yet1other.bit.assistant

import com.yet1other.bit.assistant.engine.AssistantEngine
import com.yet1other.bit.assistant.engine.GenerationRequest
import com.yet1other.bit.assistant.engine.Prompts
import com.yet1other.bit.assistant.engine.Turn
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.assistant.AssistantDao
import com.yet1other.bit.database.assistant.AssistantRow
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerLength
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AnswerStyle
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
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [AssistantRepository] over the built-in [engine], the assistant table and the `setting` rows (ADR-051). One
 * answer at a time: a second ask waits for the first. Each answer runs in its collector's coroutine, so leaving the
 * chat stops it; what was written is stored as Stopped.
 */
@SingleIn(AppScope::class)
@Inject
internal class DefaultAssistantRepository(
    private val engine: AssistantEngine,
    private val dao: AssistantDao,
    private val settingDao: SettingDao,
    private val wall: WallClock,
    private val language: PhoneLanguage,
) : AssistantRepository {

    private val answering = Mutex()
    private val modelState = MutableStateFlow<ModelState>(ModelState.Checking)

    override val model: BuiltInModel get() = engine.model

    override val controls: AnswerControls get() = engine.controls

    override val phoneLanguage: String get() = language.ownName()

    override val state: Flow<ModelState> = modelState.asStateFlow()

    override suspend fun refresh() {
        modelState.value = engine.state()
    }

    override suspend fun prepare() {
        engine.prepare().collect { modelState.value = it }
    }

    override val enabled: Flow<Boolean> = settingDao.value(ENABLED).map { it != OFF }

    override suspend fun setEnabled(on: Boolean) = settingDao.put(ENABLED, if (on) ON else OFF)

    override val settings: Flow<AnswerSettings> = combine(
        settingDao.value(STYLE),
        settingDao.value(LENGTH),
        settingDao.value(TEMPERATURE),
        settingDao.value(TOP_K),
        settingDao.value(GREEDY),
    ) { style, length, temperature, topK, greedy ->
        val controls = engine.controls
        AnswerSettings(
            style = AnswerStyle.entries.firstOrNull { it.name == style } ?: AnswerStyle.Balanced,
            length = AnswerLength.entries.firstOrNull { it.name == length } ?: AnswerLength.Medium,
            temperature = temperature?.toFloatOrNull()
                ?.takeIf { controls.temperature }
                ?.coerceIn(AnswerSettings.MIN_TEMPERATURE, AnswerSettings.MAX_TEMPERATURE),
            topK = topK?.toIntOrNull()?.takeIf { controls.topK }?.coerceIn(AnswerSettings.MIN_TOP_K, AnswerSettings.MAX_TOP_K),
            greedy = controls.greedy && greedy == ON,
        )
    }

    override suspend fun setSettings(settings: AnswerSettings) {
        settingDao.put(STYLE, settings.style.name)
        settingDao.put(LENGTH, settings.length.name)
        settingDao.put(TEMPERATURE, settings.temperature?.toString().orEmpty())
        settingDao.put(TOP_K, settings.topK?.toString().orEmpty())
        settingDao.put(GREEDY, if (settings.greedy) ON else OFF)
    }

    override val readScope: Flow<ReadScope> =
        settingDao.value(READ_SCOPE).map { value -> ReadScope.entries.firstOrNull { it.name == value } ?: ReadScope.MessageAndBefore }

    override suspend fun setReadScope(scope: ReadScope) = settingDao.put(READ_SCOPE, scope.name)

    override fun messages(): Flow<List<AssistantMessage>> = dao.messages().map { rows -> rows.map { it.toMessage() } }

    override fun ask(text: String): Flow<Answer> = flow {
        val question = text.trim()
        if (question.isEmpty()) return@flow
        dao.insert(mine = true, body = question, model = null, tool = null, outcome = null, newChat = false, createdAtMs = wall.nowEpochMs())
        val rows = dao.messages().first()
        val turns = rows.drop(rows.indexOfLast { it.newChat } + 1)
            .filter { it.outcome == null || it.mine }
            .map { Turn(user = it.mine, text = it.body) }
        answer(Prompts.ASSISTANT, Prompts.fit(turns), tool = null, store = true)
    }

    override fun runTool(tool: ReplyTool, on: AssistantMessageId): Flow<Answer> = flow {
        val source = dao.message(on.value)?.takeIf { !it.mine && !it.newChat && it.body.isNotBlank() } ?: return@flow
        val (instructions, task) = Prompts.replyTool(tool, language.englishName())
        answer(instructions, listOf(Turn(user = true, text = task + "\n\n" + Prompts.quoted(source.body, emptyList()))), tool, store = true)
    }

    override fun runChatTool(tool: ChatTool, text: String, context: List<String>): Flow<Answer> = flow {
        if (text.isBlank() && context.isEmpty()) return@flow
        val scope = readScope.first()
        val before = if (scope == ReadScope.MessageOnly && tool != ChatTool.SummariseToday) emptyList() else context.takeLast(CONTEXT_MESSAGES)
        val task = Prompts.chatTool(tool, language.englishName())
        answer(Prompts.TOOL, listOf(Turn(user = true, text = task + "\n\n" + Prompts.quoted(text, before))), tool = null, store = false)
    }

    override suspend fun newChat() {
        dao.insert(mine = false, body = "", model = null, tool = null, outcome = null, newChat = true, createdAtMs = wall.nowEpochMs())
    }

    override suspend fun clear() = dao.clear()

    /** Writes one answer and, when [store], keeps it as a reply: whole, Stopped (cancelled) or Failed. */
    private suspend fun FlowCollector<Answer>.answer(instructions: String, turns: List<Turn>, tool: ReplyTool?, store: Boolean) {
        answering.withLock {
            val settings = settings.first()
            val request = GenerationRequest(
                instructions = instructions,
                turns = turns,
                temperature = if (settings.greedy) null else Prompts.temperature(settings),
                topK = settings.topK,
                greedy = settings.greedy,
                maxTokens = Prompts.maxTokens(settings.length),
            )
            var written = ""
            try {
                engine.generate(request).collect { answer ->
                    when (answer) {
                        is Answer.Writing -> written = answer.text
                        is Answer.Done -> {
                            written = answer.text
                            if (store) keep(written, tool, outcome = null)
                        }
                        is Answer.Failed -> {
                            if (store) keep(written, tool, outcome = answer.error.name)
                            if (answer.error == AssistantError.Unavailable) modelState.value = engine.state()
                        }
                    }
                    emit(answer)
                }
            } catch (cancelled: CancellationException) {
                if (store && written.isNotBlank()) withContext(NonCancellable) { keep(written, tool, outcome = STOPPED) }
                throw cancelled
            }
        }
    }

    private suspend fun keep(text: String, tool: ReplyTool?, outcome: String?) {
        dao.insert(
            mine = false,
            body = text.trim(),
            model = engine.model.name,
            tool = tool?.name,
            outcome = outcome,
            newChat = false,
            createdAtMs = wall.nowEpochMs(),
        )
    }

    private fun AssistantRow.toMessage() = AssistantMessage(
        id = AssistantMessageId(id),
        mine = mine,
        text = body,
        at = Instant.fromEpochMilliseconds(createdAtMs),
        model = model?.let { name -> BuiltInModel.entries.firstOrNull { it.name == name } },
        tool = tool?.let { name -> ReplyTool.entries.firstOrNull { it.name == name } },
        end = when (outcome) {
            null -> ReplyEnd.Complete
            STOPPED -> ReplyEnd.Stopped
            else -> ReplyEnd.Failed(AssistantError.entries.firstOrNull { it.name == outcome } ?: AssistantError.Other)
        },
        newChat = newChat,
    )

    private companion object {
        const val ENABLED = "assistant_enabled"
        const val STYLE = "assistant_style"
        const val LENGTH = "assistant_length"
        const val TEMPERATURE = "assistant_temperature"
        const val TOP_K = "assistant_top_k"
        const val GREEDY = "assistant_greedy"
        const val READ_SCOPE = "assistant_read_scope"
        const val ON = "on"
        const val OFF = "off"
        const val STOPPED = "STOPPED"

        /** C15 "The message and 20 before it". */
        const val CONTEXT_MESSAGES = 20
    }
}
