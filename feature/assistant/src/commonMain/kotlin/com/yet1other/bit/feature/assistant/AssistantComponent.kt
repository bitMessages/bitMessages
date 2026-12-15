package com.yet1other.bit.feature.assistant

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.domain.assistant.UnavailableReason

/**
 * The assistant's chat (ADR-050; design AiChat, Assistant-states, -settings, -controls, -tools): a contact named
 * "Assistant" with "{model} · on this phone" under it. Questions go to the phone's built-in model (Gemini Nano on
 * Android, Apple Intelligence on iOS) and never leave the phone. The answer appears as it is written ("Writing on
 * this phone…"); Stop replaces Send while it writes.
 *
 * Sheets ([Model.sheet]): the model sheet from the header (the built-in model, and the downloadable models as "Not
 * available yet"), the answer settings from the style chip (style, length and only the controls the model really
 * has), the tools on a long-pressed reply, the chat menu and the Clear confirmation.
 */
interface AssistantComponent {
    val model: Value<Model>

    fun onBackClicked()

    fun onTextChanged(text: String)

    fun onSendClicked()

    /** Stops the answer being written; what was written stays, marked "Stopped". */
    fun onStopClicked()

    /** Asks the last question again after a failed answer. */
    fun onRetryClicked()

    /** "Get it ready": the system fetches its own model (Android, when it lists it as downloadable). */
    fun onPrepareClicked()

    /** "Check again" after the model was off, not ready or missing (e.g. Apple Intelligence turned on since). */
    fun onCheckAgainClicked()

    /** The header pill: the model sheet. */
    fun onModelClicked()

    /** The style chip in the composer: the answer settings. */
    fun onStyleClicked()

    fun onMenuClicked()

    fun onMenuAction(action: MenuAction)

    /** Long press on a reply: "Do more with this message". */
    fun onReplyLongPressed(id: AssistantMessageId)

    fun onToolClicked(tool: ReplyTool)

    /** An edit in the answer settings sheet; saved only with [onSettingsDone]. */
    fun onSettingsChanged(settings: AnswerSettings)

    fun onSettingsReset()

    fun onSettingsDone()

    fun onClearConfirmed()

    fun onSheetDismissed()

    data class Model(
        val assistant: BuiltInModel?,
        val status: Status,
        /** Oldest first. */
        val messages: List<Message>,
        /** The answer being written; null when none. */
        val writing: Writing?,
        val text: String,
        val canSend: Boolean,
        /** Stop replaces Send. */
        val answering: Boolean,
        /** The composer's style chip. */
        val style: AnswerStyle,
        val sheet: Sheet?,
    )

    sealed interface Status {
        data object Checking : Status

        data object Ready : Status

        /** The system is getting its model ready ([inProgress]) or can be asked to ([canStart]: "Get it ready"). */
        data class Preparing(val inProgress: Boolean, val canStart: Boolean) : Status

        data class Unavailable(val reason: UnavailableReason) : Status

        /** Turned off in Settings › Assistant. */
        data object Off : Status
    }

    sealed interface Message {
        val id: AssistantMessageId

        /** Your question: text and time. */
        data class Question(override val id: AssistantMessageId, val text: String, val time: String) : Message

        /**
         * An answer: "AI · {model}", the text, the time, and what made it: [tool] (a tool on a reply), [stopped]
         * (Stop), [error] (it failed; the text is what was written before).
         */
        data class Reply(
            override val id: AssistantMessageId,
            val text: String,
            val time: String,
            val model: BuiltInModel?,
            val tool: ReplyTool?,
            val stopped: Boolean,
            val error: AssistantError?,
        ) : Message

        /** "New chat": the assistant does not read what is above. */
        data class NewChat(override val id: AssistantMessageId, val time: String) : Message
    }

    /** [text] "" = nothing written yet ("Writing on this phone…"). [tool]: a tool is writing it. */
    data class Writing(val text: String, val tool: ReplyTool?)

    sealed interface Sheet {
        /** "All run only on this phone. Switching keeps this chat." */
        data class Models(val current: BuiltInModel?, val status: Status, val later: List<LaterModel>) : Sheet

        /** "For {model}. New answers use them." [controls]: only what the model has; no thinking toggle. */
        data class Settings(
            val assistant: BuiltInModel?,
            val settings: AnswerSettings,
            val controls: AnswerControls,
            val changed: Boolean,
        ) : Sheet

        /** "Do more with this message" on a reply; [language] for "Translate to {language}". */
        data class Tools(val reply: AssistantMessageId, val text: String, val language: String) : Sheet

        data object Menu : Sheet

        data object ConfirmClear : Sheet
    }

    /** A downloadable model of the design, shown as "Not available yet" (no download in v1). */
    data class LaterModel(val name: String, val abilities: String)

    enum class MenuAction { AnswerSettings, NewChat, Clear }

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): AssistantComponent
    }
}
