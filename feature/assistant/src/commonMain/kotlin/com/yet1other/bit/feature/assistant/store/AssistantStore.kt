package com.yet1other.bit.feature.assistant.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AssistantMessage
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.ReplyTool

internal interface AssistantStore : Store<AssistantStore.Intent, AssistantStore.State, Nothing> {

    sealed interface Intent {
        data class ChangeText(val text: String) : Intent

        data object Send : Intent

        data object Stop : Intent

        data object Retry : Intent

        data object Prepare : Intent

        /** Reads again whether the built-in model can answer. */
        data object Refresh : Intent

        data class RunTool(val tool: ReplyTool, val on: AssistantMessageId) : Intent

        data class SaveSettings(val settings: AnswerSettings) : Intent

        data object NewChat : Intent

        data object Clear : Intent
    }

    data class State(
        val assistant: BuiltInModel?,
        val controls: AnswerControls,
        val language: String,
        val modelState: ModelState = ModelState.Checking,
        val enabled: Boolean = true,
        val settings: AnswerSettings = AnswerSettings(),
        val messages: List<AssistantMessage> = emptyList(),
        val text: String = "",
        /** The answer being written: null when none; "" before its first words. */
        val writing: String? = null,
        val writingTool: ReplyTool? = null,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class ModelStateChanged(val state: ModelState) : Msg
        data class EnabledChanged(val on: Boolean) : Msg
        data class SettingsLoaded(val settings: AnswerSettings) : Msg
        data class MessagesLoaded(val messages: List<AssistantMessage>) : Msg
        data class TextChanged(val text: String) : Msg
        data class Writing(val text: String?, val tool: ReplyTool?) : Msg
    }
}

/** Send is on with a question, a ready model, and no answer being written. */
internal fun AssistantStore.State.canSend(): Boolean =
    enabled && modelState == ModelState.Ready && writing == null && text.isNotBlank()

/** The last question, when the answer after it failed. */
internal fun AssistantStore.State.retryable(): String? {
    val last = messages.lastOrNull() ?: return null
    if (last.mine || last.end !is com.yet1other.bit.domain.assistant.ReplyEnd.Failed || last.tool != null) return null
    return messages.dropLast(1).lastOrNull()?.takeIf { it.mine }?.text
}
