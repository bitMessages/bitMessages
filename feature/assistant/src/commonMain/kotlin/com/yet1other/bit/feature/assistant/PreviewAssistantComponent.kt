package com.yet1other.bit.feature.assistant

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.assistant.AnswerControls
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.domain.assistant.UnavailableReason
import com.yet1other.bit.feature.assistant.AssistantComponent.LaterModel
import com.yet1other.bit.feature.assistant.AssistantComponent.MenuAction
import com.yet1other.bit.feature.assistant.AssistantComponent.Message
import com.yet1other.bit.feature.assistant.AssistantComponent.Model
import com.yet1other.bit.feature.assistant.AssistantComponent.Sheet
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.feature.assistant.AssistantComponent.Writing

/** For Compose previews and UI tests: the frames of Assistant-states, -settings and -tools. */
class PreviewAssistantComponent(state: State = State.Chat) : AssistantComponent {

    enum class State { Chat, Writing, Empty, Preparing, Unavailable, Models, Settings, Tools, Menu }

    override val model: Value<Model> = MutableValue(model(state))

    override fun onBackClicked() = Unit
    override fun onTextChanged(text: String) = Unit
    override fun onSendClicked() = Unit
    override fun onStopClicked() = Unit
    override fun onRetryClicked() = Unit
    override fun onPrepareClicked() = Unit
    override fun onCheckAgainClicked() = Unit
    override fun onModelClicked() = Unit
    override fun onStyleClicked() = Unit
    override fun onMenuClicked() = Unit
    override fun onMenuAction(action: MenuAction) = Unit
    override fun onReplyLongPressed(id: AssistantMessageId) = Unit
    override fun onToolClicked(tool: ReplyTool) = Unit
    override fun onSettingsChanged(settings: AnswerSettings) = Unit
    override fun onSettingsReset() = Unit
    override fun onSettingsDone() = Unit
    override fun onClearConfirmed() = Unit
    override fun onSheetDismissed() = Unit

    private companion object {
        val MESSAGES = listOf(
            Message.Question(AssistantMessageId(1), "How do I keep my phone charged for three days without power?", "14:02"),
            Message.Reply(
                id = AssistantMessageId(2),
                text = "Turn on battery saver, lower the screen brightness and keep the phone warm. Charge it fully " +
                    "whenever you can, and turn Bluetooth off when you are not using the mesh.",
                time = "14:02",
                model = BuiltInModel.GeminiNano,
                tool = null,
                stopped = false,
                error = null,
            ),
            Message.Question(AssistantMessageId(3), "Shorter, please", "14:03"),
            Message.Reply(AssistantMessageId(4), "", "14:03", BuiltInModel.GeminiNano, null, false, AssistantError.Busy),
        )

        fun model(state: State): Model {
            val base = Model(
                assistant = BuiltInModel.GeminiNano,
                status = Status.Ready,
                messages = MESSAGES,
                writing = null,
                text = "",
                canSend = false,
                answering = false,
                style = AnswerStyle.Balanced,
                sheet = null,
            )
            return when (state) {
                State.Chat -> base
                State.Writing -> base.copy(
                    messages = MESSAGES.take(3),
                    writing = Writing("Battery saver on, screen dim, Bluetooth off", null),
                    answering = true,
                )
                State.Empty -> base.copy(messages = emptyList(), text = "What can you do?", canSend = true)
                State.Preparing -> base.copy(messages = emptyList(), status = Status.Preparing(inProgress = false, canStart = true))
                State.Unavailable -> base.copy(messages = emptyList(), status = Status.Unavailable(UnavailableReason.NotOnThisPhone))
                State.Models -> base.copy(
                    sheet = Sheet.Models(
                        BuiltInModel.GeminiNano,
                        Status.Ready,
                        listOf(LaterModel("Gemma 4 E2B", "Text · Photos · Voice · Thinking"), LaterModel("Qwen3 4B", "Text · Thinking")),
                    ),
                )
                State.Settings -> base.copy(
                    sheet = Sheet.Settings(
                        BuiltInModel.GeminiNano,
                        AnswerSettings(style = AnswerStyle.Precise, temperature = 0.4f, topK = 20),
                        AnswerControls(temperature = true, topK = true, greedy = false),
                        changed = true,
                    ),
                )
                State.Tools -> base.copy(sheet = Sheet.Tools(AssistantMessageId(2), MESSAGES[1].let { (it as Message.Reply).text }, "Русский"))
                State.Menu -> base.copy(sheet = Sheet.Menu)
            }
        }
    }
}
