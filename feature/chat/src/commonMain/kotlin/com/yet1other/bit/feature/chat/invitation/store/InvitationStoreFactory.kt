package com.yet1other.bit.feature.chat.invitation.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class InvitationStoreFactory(private val storeFactory: StoreFactory, private val groups: GroupRepository) {

    fun create(chat: ChatId): InvitationStore =
        object : InvitationStore, Store<InvitationStore.Intent, InvitationStore.State, InvitationStore.Label> by storeFactory.create(
            name = "InvitationStore",
            initialState = InvitationStore.State(),
            bootstrapper = SimpleBootstrapper(InvitationStore.Action.Observe),
            executorFactory = { ExecutorImpl(chat) },
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl(private val chat: ChatId) :
        CoroutineExecutor<InvitationStore.Intent, InvitationStore.Action, InvitationStore.State, InvitationStore.Msg, InvitationStore.Label>() {

        override fun executeAction(action: InvitationStore.Action) {
            when (action) {
                InvitationStore.Action.Observe -> scope.launch { groups.group(chat).collect(::onGroup) }
            }
        }

        /** What is no invitation any more is the chat's to show: this page keeps what it says until it is closed. */
        private fun onGroup(group: Group?) {
            when {
                group?.summary?.membership == GroupMembership.Invited -> dispatch(InvitationStore.Msg.Loaded(group))
                // Read before and gone now, and not by your own answer.
                group == null && state().group != null && !state().answering -> dispatch(InvitationStore.Msg.TakenBack)
            }
        }

        override fun executeIntent(intent: InvitationStore.Intent) {
            if (state().answering || state().gone) return
            dispatch(InvitationStore.Msg.Answering(true))
            scope.launch {
                storing(
                    onNotStored = {
                        dispatch(InvitationStore.Msg.Answering(false))
                        publish(InvitationStore.Label.NotSaved)
                    },
                ) {
                    when (intent) {
                        InvitationStore.Intent.Join -> if (!groups.join(chat)) dispatch(InvitationStore.Msg.TakenBack)
                        InvitationStore.Intent.Decline -> {
                            groups.decline(chat)
                            publish(InvitationStore.Label.Declined)
                        }
                    }
                }
            }
        }
    }

    private object ReducerImpl : Reducer<InvitationStore.State, InvitationStore.Msg> {
        override fun InvitationStore.State.reduce(msg: InvitationStore.Msg): InvitationStore.State =
            when (msg) {
                is InvitationStore.Msg.Loaded -> copy(group = msg.group, gone = false)
                is InvitationStore.Msg.Answering -> copy(answering = msg.on)
                InvitationStore.Msg.TakenBack -> copy(gone = true, answering = false)
            }
    }
}
