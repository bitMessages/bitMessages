package com.yet1other.bit.feature.groups.info.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@Inject
internal class GroupInfoStoreFactory(
    private val storeFactory: StoreFactory,
    private val groups: GroupRepository,
    private val chats: ChatRepository,
    private val blocks: BlockRepository,
) {

    fun create(chat: ChatId): GroupInfoStore =
        object :
            GroupInfoStore,
            Store<GroupInfoStore.Intent, GroupInfoStore.State, GroupInfoStore.Label> by storeFactory.create(
                name = "GroupInfoStore",
                initialState = GroupInfoStore.State(),
                bootstrapper = SimpleBootstrapper(GroupInfoStore.Action.Observe),
                executorFactory = { ExecutorImpl(chat) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val chat: ChatId) :
        CoroutineExecutor<
            GroupInfoStore.Intent,
            GroupInfoStore.Action,
            GroupInfoStore.State,
            GroupInfoStore.Msg,
            GroupInfoStore.Label,
        >() {

        override fun executeAction(action: GroupInfoStore.Action) {
            when (action) {
                GroupInfoStore.Action.Observe -> {
                    scope.launch { groups.group(chat).collect(::onGroup) }
                    scope.launch {
                        chats.chat(chat).filterNotNull().collect { dispatch(GroupInfoStore.Msg.MutedLoaded(it.muted)) }
                    }
                }
            }
        }

        /** Null before the first group may only mean that this phone cannot read its keys yet. */
        private fun onGroup(group: Group?) {
            if (group != null) dispatch(GroupInfoStore.Msg.GroupLoaded(group))
            val ended = if (group == null) state().group != null else group.summary.membership != GroupMembership.Member
            if (ended) publish(GroupInfoStore.Label.Ended)
        }

        override fun executeIntent(intent: GroupInfoStore.Intent) {
            scope.launch {
                storing(onNotStored = { publish(GroupInfoStore.Label.NotSaved) }) {
                    when (intent) {
                        GroupInfoStore.Intent.ToggleMute -> chats.setMuted(setOf(chat), !state().muted)
                        is GroupInfoStore.Intent.OpenPrivate -> {
                            val private = chats.privateChat(intent.peer)
                            publish(
                                when {
                                    private == null -> GroupInfoStore.Label.NoPrivateChat
                                    intent.profile -> GroupInfoStore.Label.OpenProfile(private)
                                    else -> GroupInfoStore.Label.OpenChat(private)
                                },
                            )
                        }
                        is GroupInfoStore.Intent.CancelInvitation ->
                            publish(
                                when (groups.remove(chat, intent.peer)) {
                                    // Invalid: it is over already.
                                    GroupChangeResult.Done,
                                    GroupChangeResult.Invalid -> GroupInfoStore.Label.InvitationCancelled
                                    GroupChangeResult.NotAllowed -> GroupInfoStore.Label.NotPossible
                                    GroupChangeResult.NotStored -> GroupInfoStore.Label.NotSaved
                                },
                            )
                        is GroupInfoStore.Intent.Unblock ->
                            if (!blocks.unblock(intent.peer)) publish(GroupInfoStore.Label.NotSaved)
                    }
                }
            }
        }
    }

    private object ReducerImpl : Reducer<GroupInfoStore.State, GroupInfoStore.Msg> {
        override fun GroupInfoStore.State.reduce(msg: GroupInfoStore.Msg): GroupInfoStore.State =
            when (msg) {
                is GroupInfoStore.Msg.GroupLoaded -> copy(group = msg.group)
                is GroupInfoStore.Msg.MutedLoaded -> copy(muted = msg.muted)
            }
    }
}
