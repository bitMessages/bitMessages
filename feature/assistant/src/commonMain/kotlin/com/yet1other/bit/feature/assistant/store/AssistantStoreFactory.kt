package com.yet1other.bit.feature.assistant.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.assistant.Answer
import com.yet1other.bit.domain.assistant.AssistantRepository
import com.yet1other.bit.domain.assistant.ReplyTool
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Inject
internal class AssistantStoreFactory(
    private val storeFactory: StoreFactory,
    private val assistant: AssistantRepository,
) {
    fun create(): AssistantStore =
        object : AssistantStore, Store<AssistantStore.Intent, AssistantStore.State, Nothing> by storeFactory.create(
            name = "AssistantStore",
            initialState = AssistantStore.State(
                assistant = assistant.model,
                controls = assistant.controls,
                language = assistant.phoneLanguage,
            ),
            bootstrapper = SimpleBootstrapper(AssistantStore.Action.Observe),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<AssistantStore.Intent, AssistantStore.Action, AssistantStore.State, AssistantStore.Msg, Nothing>() {

        /** The answer being written; cancelled by Stop and when the chat closes (the store goes with it). */
        private var answer: Job? = null
        private var disposed = false

        override fun dispose() {
            disposed = true
            super.dispose()
        }

        override fun executeAction(action: AssistantStore.Action) {
            when (action) {
                AssistantStore.Action.Observe -> {
                    scope.launch { assistant.state.collect { dispatch(AssistantStore.Msg.ModelStateChanged(it)) } }
                    scope.launch { assistant.enabled.collect { dispatch(AssistantStore.Msg.EnabledChanged(it)) } }
                    scope.launch { assistant.settings.collect { dispatch(AssistantStore.Msg.SettingsLoaded(it)) } }
                    scope.launch { assistant.messages().collect { dispatch(AssistantStore.Msg.MessagesLoaded(it)) } }
                    scope.launch { assistant.refresh() }
                }
            }
        }

        override fun executeIntent(intent: AssistantStore.Intent) {
            when (intent) {
                is AssistantStore.Intent.ChangeText -> dispatch(AssistantStore.Msg.TextChanged(intent.text))
                AssistantStore.Intent.Send -> send()
                AssistantStore.Intent.Stop -> answer?.cancel()
                AssistantStore.Intent.Retry -> state().retryable()?.let { write(assistant.ask(it), tool = null) }
                AssistantStore.Intent.Prepare -> scope.launch { assistant.prepare() }
                AssistantStore.Intent.Refresh -> scope.launch { assistant.refresh() }
                is AssistantStore.Intent.RunTool -> write(assistant.runTool(intent.tool, intent.on), intent.tool)
                is AssistantStore.Intent.SaveSettings -> scope.launch { assistant.setSettings(intent.settings) }
                AssistantStore.Intent.NewChat -> scope.launch { assistant.newChat() }
                AssistantStore.Intent.Clear -> {
                    answer?.cancel()
                    scope.launch { assistant.clear() }
                }
            }
        }

        private fun send() {
            val state = state()
            if (!state.canSend()) return
            dispatch(AssistantStore.Msg.TextChanged(""))
            write(assistant.ask(state.text), tool = null)
        }

        private fun write(answers: Flow<Answer>, tool: ReplyTool?) {
            if (state().writing != null || answer?.isActive == true) return
            dispatch(AssistantStore.Msg.Writing("", tool))
            answer = scope.launch {
                try {
                    answers.collect { if (it is Answer.Writing) dispatch(AssistantStore.Msg.Writing(it.text, tool)) }
                } finally {
                    if (!disposed) dispatch(AssistantStore.Msg.Writing(null, null))
                }
            }
        }
    }

    private object ReducerImpl : Reducer<AssistantStore.State, AssistantStore.Msg> {
        override fun AssistantStore.State.reduce(msg: AssistantStore.Msg): AssistantStore.State =
            when (msg) {
                is AssistantStore.Msg.ModelStateChanged -> copy(modelState = msg.state)
                is AssistantStore.Msg.EnabledChanged -> copy(enabled = msg.on)
                is AssistantStore.Msg.SettingsLoaded -> copy(settings = msg.settings)
                is AssistantStore.Msg.MessagesLoaded -> copy(messages = msg.messages)
                is AssistantStore.Msg.TextChanged -> copy(text = msg.text)
                is AssistantStore.Msg.Writing -> copy(writing = msg.text, writingTool = msg.tool)
            }
    }
}
