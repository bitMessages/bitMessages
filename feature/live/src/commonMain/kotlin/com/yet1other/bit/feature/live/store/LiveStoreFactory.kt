package com.yet1other.bit.feature.live.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.live.LiveSendResult
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class LiveStoreFactory(
    private val storeFactory: StoreFactory,
    private val live: LiveRepository,
) {
    fun create(): LiveStore =
        object : LiveStore, Store<LiveStore.Intent, LiveStore.State, Nothing> by storeFactory.create(
            name = "LiveStore",
            initialState = LiveStore.State(),
            bootstrapper = SimpleBootstrapper(LiveStore.Action.Observe),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<LiveStore.Intent, LiveStore.Action, LiveStore.State, LiveStore.Msg, Nothing>() {

        override fun executeAction(action: LiveStore.Action) {
            when (action) {
                LiveStore.Action.Observe -> {
                    scope.launch { live.area.collect { dispatch(LiveStore.Msg.AreaChanged(it.inArea)) } }
                    scope.launch { live.entries().collect { dispatch(LiveStore.Msg.EntriesLoaded(it)) } }
                }
            }
        }

        override fun executeIntent(intent: LiveStore.Intent) {
            when (intent) {
                is LiveStore.Intent.ChangeText -> dispatch(LiveStore.Msg.TextChanged(intent.text))
                LiveStore.Intent.Send -> send()
                is LiveStore.Intent.Reply ->
                    if (state().entries.any { it is LiveEntry.Message && it.key == intent.key }) {
                        dispatch(LiveStore.Msg.ReplyChanged(intent.key))
                    }
                LiveStore.Intent.CancelReply -> dispatch(LiveStore.Msg.ReplyChanged(null))
            }
        }

        private fun send() {
            val state = state()
            if (!state.canSend()) return
            val draft = state.text
            dispatch(LiveStore.Msg.Sending(true))
            scope.launch {
                val result = live.send(draft, state.replyTo)
                // A broadcast is in the history once Sent; the composer clears only then, and only if nobody
                // typed meanwhile. Otherwise the draft stays, and OutOfArea says so: for 10 s after the last link is
                // lost the area still counts its peer, so Send is on but nobody takes the message.
                if (result == LiveSendResult.Sent) {
                    if (state().text == draft) dispatch(LiveStore.Msg.TextChanged(""))
                    if (state().replyTo == state.replyTo) dispatch(LiveStore.Msg.ReplyChanged(null))
                }
                dispatch(LiveStore.Msg.Sending(false))
                if (result == LiveSendResult.OutOfArea) dispatch(LiveStore.Msg.NotSent)
            }
        }
    }

    private object ReducerImpl : Reducer<LiveStore.State, LiveStore.Msg> {
        override fun LiveStore.State.reduce(msg: LiveStore.Msg): LiveStore.State =
            when (msg) {
                is LiveStore.Msg.AreaChanged -> copy(inArea = msg.inArea, notSent = notSent && msg.inArea > 0)
                // A reply to a message that left the history (retention) is dropped with it.
                is LiveStore.Msg.EntriesLoaded -> copy(
                    entries = msg.entries,
                    replyTo = replyTo?.takeIf { key -> msg.entries.any { it is LiveEntry.Message && it.key == key } },
                )
                is LiveStore.Msg.TextChanged -> copy(text = msg.text, notSent = false)
                is LiveStore.Msg.ReplyChanged -> copy(replyTo = msg.key)
                is LiveStore.Msg.Sending -> copy(sending = msg.on, notSent = false)
                // Out of the area the composer already says that sending is off.
                LiveStore.Msg.NotSent -> copy(notSent = inArea > 0)
            }
    }
}
