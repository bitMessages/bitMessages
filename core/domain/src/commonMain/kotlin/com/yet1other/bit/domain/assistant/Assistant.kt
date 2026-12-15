package com.yet1other.bit.domain.assistant

import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * The model built into the phone's system, the only kind v1 runs (C14): nothing is downloaded by the app. iOS 26:
 * Apple Intelligence (Foundation Models); Android: Gemini Nano through AICore (ML Kit Prompt API). The models
 * that are downloaded (Gemma, Qwen and the rest of the design's catalogue) are shown as not available yet.
 */
enum class BuiltInModel { AppleIntelligence, GeminiNano }

/**
 * What the built-in model lets one answer be tuned with (C15 Advanced): only these controls are shown. Apple:
 * temperature and "Always pick the likeliest words" (greedy). Gemini Nano: temperature and top-k. Neither has a
 * thinking mode, so the Think chip is not shown.
 */
data class AnswerControls(val temperature: Boolean, val topK: Boolean, val greedy: Boolean)

/** Whether the built-in model can answer now. Read again with [AssistantRepository.refresh]. */
sealed interface ModelState {
    data object Checking : ModelState

    data object Ready : ModelState

    /**
     * The phone has the model but the system is still getting it ready (Apple: model not ready; Gemini Nano:
     * AICore has not fetched it yet). [canStart]: the app may ask the system to start ([AssistantRepository.prepare],
     * Android only); [inProgress]: the system is on it.
     */
    data class Preparing(val inProgress: Boolean, val canStart: Boolean) : ModelState

    data class Unavailable(val reason: UnavailableReason) : ModelState
}

enum class UnavailableReason {
    /** This phone has no built-in model (not eligible, no AICore, iOS older than 26). */
    NotOnThisPhone,

    /** iOS: Apple Intelligence is off in Settings. */
    TurnedOffInSystem,

    /** Android: AICore needs a system update first. */
    NeedsSystemUpdate,

    /** Android: not enough free space for AICore to get the model ready. */
    NotEnoughSpace,

    Unknown,
}

/** C15 Style: Precise (temperature 0.2), Balanced (the model's default), Creative (1.2). */
enum class AnswerStyle { Precise, Balanced, Creative }

/** C15 Answer length: a limit on the answer's tokens (about 150, 400, 800). */
enum class AnswerLength { Short, Medium, Long }

/**
 * C15, one set for the built-in model ("New answers use them"). [temperature] / [topK] null = from [style] and the
 * model's default; set only through a control in [AnswerControls]. [greedy] only where [AnswerControls.greedy].
 */
data class AnswerSettings(
    val style: AnswerStyle = AnswerStyle.Balanced,
    val length: AnswerLength = AnswerLength.Medium,
    val temperature: Float? = null,
    val topK: Int? = null,
    val greedy: Boolean = false,
) {
    companion object {
        const val MIN_TEMPERATURE = 0f
        const val MAX_TEMPERATURE = 2f
        const val MIN_TOP_K = 1
        const val MAX_TOP_K = 100
    }
}

/** C15 "What the assistant can read" in a chat: the message and 20 before it, or only the message. */
enum class ReadScope { MessageAndBefore, MessageOnly }

/** C19 tools on an assistant reply; each result is a new reply labelled with the tool. */
enum class ReplyTool { Summarise, MakeShorter, Translate, CheckSpelling, RewriteFriendlier, RewriteMoreFormal, RewriteSimpler }

/** C19 in a chat with a person ("Ask the assistant" on a message): nothing is sent, the other person is not told. */
enum class ChatTool { Translate, Explain, SuggestReplies, SummariseToday }

@JvmInline
value class AssistantMessageId(val value: Long)

/** Why an answer stopped before its end, or did not start. */
enum class AssistantError {
    /** The model is answering for another app (Gemini Nano BUSY). */
    Busy,

    /** Android's per-app battery quota for AICore is used up for now. */
    Quota,

    /** The app went to the background: built-in models answer only in the foreground. */
    Background,

    /** The question and the chat so far are more than the model can read. */
    TooLong,

    /** The model is not ready or not on this phone. */
    Unavailable,

    Other,
}

/** How a stored reply ended. */
sealed interface ReplyEnd {
    data object Complete : ReplyEnd

    /** Stop, or the chat was closed while it was writing: what was written stays. */
    data object Stopped : ReplyEnd

    data class Failed(val error: AssistantError) : ReplyEnd
}

/** One line of the assistant chat, oldest first. [mine]: your question; else the assistant's reply. */
data class AssistantMessage(
    val id: AssistantMessageId,
    val mine: Boolean,
    val text: String,
    val at: Instant,
    /** The model that wrote a reply; null for your own. */
    val model: BuiltInModel?,
    /** The tool a reply is the result of (C19 "Summarise · Gemini Nano"). */
    val tool: ReplyTool?,
    val end: ReplyEnd,
    /** A "New chat" line: nothing above it is read as context any more ([text] is empty). */
    val newChat: Boolean = false,
)

/** A reply as it is written: the whole text so far, then the end. */
sealed interface Answer {
    data class Writing(val text: String) : Answer

    data class Done(val text: String) : Answer

    data class Failed(val error: AssistantError) : Answer
}

/**
 * The assistant (C14-C19): a chat on this phone with the built-in model. The chat is stored in the app database,
 * so the emergency wipe always erases it; nothing is ever sent over the mesh. A reply is written only while
 * something collects its [Answer] flow (the chat on screen); cancelling the collection stops it, and what was
 * written is kept as [ReplyEnd.Stopped].
 */
interface AssistantRepository {
    /** The built-in model of this platform; null where the build has none. */
    val model: BuiltInModel?

    val controls: AnswerControls

    /** The phone's language in its own words ("русский", "English"): what Translate translates into. */
    val phoneLanguage: String

    val state: Flow<ModelState>

    /** Asks the system again (on opening the chat, after returning to the app). */
    suspend fun refresh()

    /** Asks the system to get the built-in model ready (Android AICore). Does nothing elsewhere. */
    suspend fun prepare()

    /** Settings "AI assistant", on by default; off hides the assistant's row and "Ask the assistant". */
    val enabled: Flow<Boolean>

    suspend fun setEnabled(on: Boolean)

    val settings: Flow<AnswerSettings>

    suspend fun setSettings(settings: AnswerSettings)

    val readScope: Flow<ReadScope>

    suspend fun setReadScope(scope: ReadScope)

    fun messages(): Flow<List<AssistantMessage>>

    /** Stores [text] as your question and writes the reply, with the chat so far as context. */
    fun ask(text: String): Flow<Answer>

    /** C19 on one of the assistant's replies: the result is a new reply labelled with [tool]. */
    fun runTool(tool: ReplyTool, on: AssistantMessageId): Flow<Answer>

    /**
     * C19 in a chat with a person: [text] is the message, [context] the messages before it, oldest first, as the
     * [readScope] allows. The result is not stored.
     */
    fun runChatTool(tool: ChatTool, text: String, context: List<String>): Flow<Answer>

    /** The menu's "New chat": a line after which the assistant reads none of the earlier lines. */
    suspend fun newChat()

    /** "Clear this chat" and "Clear assistant chats": every line of the assistant chat. */
    suspend fun clear()
}
