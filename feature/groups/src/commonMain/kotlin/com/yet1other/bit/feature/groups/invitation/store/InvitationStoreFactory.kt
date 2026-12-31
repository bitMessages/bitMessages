package com.yet1other.bit.feature.groups.invitation.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@Inject
internal class InvitationStoreFactory(
    private val storeFactory: StoreFactory,
    private val groups: GroupRepository,
    private val chats: ChatRepository,
) {

    fun create(chat: ChatId): InvitationStore =
        object :
            InvitationStore,
            Store<InvitationStore.Intent, InvitationStore.State, InvitationStore.Label> by storeFactory.create(
                name = "InvitationStore",
                initialState = InvitationStore.State(),
                bootstrapper = SimpleBootstrapper(InvitationStore.Action.Observe),
                executorFactory = { ExecutorImpl(chat) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val chat: ChatId) :
        CoroutineExecutor<
            InvitationStore.Intent,
            InvitationStore.Action,
            InvitationStore.State,
            InvitationStore.Msg,
            InvitationStore.Label,
        >() {

        override fun executeAction(action: InvitationStore.Action) {
            when (action) {
                InvitationStore.Action.Observe -> {
                    // Seen: no longer unread in the list, and its notification goes.
                    scope.launch {
                        storing(onNotStored = { Log.w(TAG, "invitation not marked as opened: not stored") }) {
                            chats.markOpened(chat)
                        }
                    }
                    scope.launch {
                        combine(groups.group(chat), chats.chat(chat)) { group, header -> group to (header != null) }
                            .collect { (group, stored) -> onGroup(group, stored) }
                    }
                }
            }
        }

        /**
         * [stored]: the phone has the chat. Then no [group] only means that it cannot be read yet, as before the keys
         * are there.
         */
        private fun onGroup(group: Group?, stored: Boolean) {
            val membership = group?.summary?.membership
            when {
                membership == GroupMembership.Invited -> dispatch(InvitationStore.Msg.Loaded(group))
                // By your own answer, which says so itself.
                state().answering -> Unit
                group == null && stored -> Unit
                membership == GroupMembership.Member -> publish(InvitationStore.Label.Joined)
                else -> dispatch(InvitationStore.Msg.TakenBack)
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
                        InvitationStore.Intent.Join ->
                            if (groups.join(chat)) publish(InvitationStore.Label.Joined)
                            else dispatch(InvitationStore.Msg.TakenBack)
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

    private companion object {
        const val TAG = "Invitation"
    }
}
