package com.yet1other.bit.feature.assistant

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.combine
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.feature.assistant.AssistantComponent.LaterModel
import com.yet1other.bit.feature.assistant.AssistantComponent.MenuAction
import com.yet1other.bit.feature.assistant.AssistantComponent.Message
import com.yet1other.bit.feature.assistant.AssistantComponent.Output
import com.yet1other.bit.feature.assistant.AssistantComponent.Sheet
import com.yet1other.bit.feature.assistant.mapper.status
import com.yet1other.bit.feature.assistant.mapper.toModel
import com.yet1other.bit.feature.assistant.store.AssistantStore
import com.yet1other.bit.feature.assistant.store.AssistantStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.datetime.TimeZone

/**
 * The sheets are plain state here (no child components): each shows what it was opened with and reports back
 * through this component. The answer settings are a draft until Done.
 */
internal class DefaultAssistantComponent(
    componentContext: ComponentContext,
    storeFactory: AssistantStoreFactory,
    private val onOutput: (Output) -> Unit,
) : AssistantComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone = TimeZone.currentSystemDefault()
    private val openSheet = MutableValue(OpenSheet(null))

    private var sheet: Sheet?
        get() = openSheet.value.sheet
        set(value) {
            openSheet.value = OpenSheet(value)
        }

    override val model: Value<AssistantComponent.Model> =
        combine(store.asValue(), openSheet) { state, open -> state.toModel(zone, open.sheet) }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onTextChanged(text: String) = store.accept(AssistantStore.Intent.ChangeText(text))

    override fun onSendClicked() = store.accept(AssistantStore.Intent.Send)

    override fun onStopClicked() = store.accept(AssistantStore.Intent.Stop)

    override fun onRetryClicked() = store.accept(AssistantStore.Intent.Retry)

    override fun onPrepareClicked() = store.accept(AssistantStore.Intent.Prepare)

    override fun onCheckAgainClicked() = store.accept(AssistantStore.Intent.Refresh)

    override fun onModelClicked() {
        val state = store.state
        sheet = Sheet.Models(current = state.assistant, status = state.status(), later = LATER)
    }

    override fun onStyleClicked() = openSettings()

    override fun onMenuClicked() {
        sheet = Sheet.Menu
    }

    override fun onMenuAction(action: MenuAction) {
        when (action) {
            MenuAction.AnswerSettings -> openSettings()
            MenuAction.NewChat -> {
                sheet = null
                store.accept(AssistantStore.Intent.NewChat)
            }
            MenuAction.Clear -> sheet = Sheet.ConfirmClear
        }
    }

    override fun onReplyLongPressed(id: AssistantMessageId) {
        val reply = store.state.toModel(zone, null).messages.firstOrNull { it.id == id } as? Message.Reply ?: return
        if (reply.text.isBlank()) return
        sheet = Sheet.Tools(reply = id, text = reply.text, language = store.state.language)
    }

    override fun onToolClicked(tool: ReplyTool) {
        val tools = sheet as? Sheet.Tools ?: return
        sheet = null
        store.accept(AssistantStore.Intent.RunTool(tool, tools.reply))
    }

    override fun onSettingsChanged(settings: AnswerSettings) {
        val open = sheet as? Sheet.Settings ?: return
        sheet = open.copy(settings = settings.within(open), changed = settings != store.state.settings)
    }

    override fun onSettingsReset() {
        val open = sheet as? Sheet.Settings ?: return
        sheet = open.copy(settings = AnswerSettings(), changed = AnswerSettings() != store.state.settings)
    }

    override fun onSettingsDone() {
        val open = sheet as? Sheet.Settings ?: return
        sheet = null
        if (open.changed) store.accept(AssistantStore.Intent.SaveSettings(open.settings))
    }

    override fun onClearConfirmed() {
        if (sheet != Sheet.ConfirmClear) return
        sheet = null
        store.accept(AssistantStore.Intent.Clear)
    }

    override fun onSheetDismissed() {
        sheet = null
    }

    private fun openSettings() {
        val state = store.state
        sheet = Sheet.Settings(state.assistant, state.settings, state.controls, changed = false)
    }

    /** Only what the model has, in range. */
    private fun AnswerSettings.within(open: Sheet.Settings) = copy(
        temperature = temperature?.takeIf { open.controls.temperature }
            ?.coerceIn(AnswerSettings.MIN_TEMPERATURE, AnswerSettings.MAX_TEMPERATURE),
        topK = topK?.takeIf { open.controls.topK }?.coerceIn(AnswerSettings.MIN_TOP_K, AnswerSettings.MAX_TOP_K),
        greedy = greedy && open.controls.greedy,
    )

    private companion object {
        /** The design's downloadable models (Assistant-states); not in v1. */
        val LATER = listOf(
            LaterModel("Gemma 4 E2B", "Text · Photos · Voice · Thinking"),
            LaterModel("Qwen3 4B", "Text · Thinking"),
        )
    }
}

/** The open sheet as a non-null value, for [combine]. */
private data class OpenSheet(val sheet: Sheet?)

@Inject
internal class DefaultAssistantComponentFactory(private val storeFactory: AssistantStoreFactory) : AssistantComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): AssistantComponent =
        DefaultAssistantComponent(componentContext, storeFactory, onOutput)
}
