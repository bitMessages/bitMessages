package com.yet1other.bit.feature.groups.invite.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.CreateGroupResult
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.groups.ByteLimit
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@Inject
internal class InviteStoreFactory(private val storeFactory: StoreFactory, private val groups: GroupRepository) {

    /** [group]: null for a new one. [saved]: who of them still can be in it is asked anew, as [InviteStore.State.candidates] come. */
    fun create(group: ChatId?, saved: InviteStore.Saved? = null): InviteStore =
        object : InviteStore, Store<InviteStore.Intent, InviteStore.State, InviteStore.Label> by storeFactory.create(
            name = "InviteStore",
            initialState = InviteStore.State(
                isNew = group == null,
                name = saved?.name.orEmpty(),
                selected = saved?.selected.orEmpty(),
                room = if (group == null) GroupLimits.MAX_MEMBERS - 1 else 0,
            ),
            bootstrapper = SimpleBootstrapper(InviteStore.Action.Observe),
            executorFactory = { ExecutorImpl(group) },
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl(private val group: ChatId?) :
        CoroutineExecutor<InviteStore.Intent, InviteStore.Action, InviteStore.State, InviteStore.Msg, InviteStore.Label>() {

        override fun executeAction(action: InviteStore.Action) {
            when (action) {
                InviteStore.Action.Observe -> {
                    scope.launch { groups.candidates(group).collect { dispatch(InviteStore.Msg.CandidatesLoaded(it)) } }
                    if (group != null) scope.launch {
                        groups.group(group).filterNotNull().collect {
                            dispatch(InviteStore.Msg.RoomChanged((GroupLimits.MAX_MEMBERS - it.summary.members).coerceAtLeast(0)))
                        }
                    }
                }
            }
        }

        override fun executeIntent(intent: InviteStore.Intent) {
            if (state().working) return
            when (intent) {
                is InviteStore.Intent.ChangeName -> dispatch(InviteStore.Msg.NameChanged(ByteLimit.fit(intent.text, GroupLimits.MAX_NAME_BYTES)))
                is InviteStore.Intent.ChangeQuery -> dispatch(InviteStore.Msg.QueryChanged(intent.query))
                is InviteStore.Intent.Toggle -> toggle(intent.id)
                InviteStore.Intent.Finish -> if (state().canFinish) finish()
            }
        }

        private fun toggle(id: PeerId) {
            val state = state()
            val selected = when {
                id in state.selected -> state.selected - id
                state.selected.size >= state.room || state.candidates.orEmpty().none { it.peer.id == id && it.obstacle == null } -> return
                else -> state.selected + id
            }
            dispatch(InviteStore.Msg.SelectionChanged(selected))
        }

        private fun finish() {
            val state = state()
            dispatch(InviteStore.Msg.Working(true))
            scope.launch {
                val label = if (group == null) {
                    when (val made = groups.create(state.name, avatar = null, state.selected)) {
                        is CreateGroupResult.Created -> InviteStore.Label.Done(made.chat)
                        CreateGroupResult.Invalid -> InviteStore.Label.NotPossible
                        CreateGroupResult.NotStored -> InviteStore.Label.NotSaved
                    }
                } else {
                    when (groups.add(group, state.selected)) {
                        GroupChangeResult.Done -> InviteStore.Label.Done(group)
                        GroupChangeResult.Invalid, GroupChangeResult.NotAllowed -> InviteStore.Label.NotPossible
                        GroupChangeResult.NotStored -> InviteStore.Label.NotSaved
                    }
                }
                // Done: the page goes, and a second tap on the way must not make another group.
                if (label !is InviteStore.Label.Done) dispatch(InviteStore.Msg.Working(false))
                publish(label)
            }
        }
    }

    private object ReducerImpl : Reducer<InviteStore.State, InviteStore.Msg> {
        override fun InviteStore.State.reduce(msg: InviteStore.Msg): InviteStore.State =
            when (msg) {
                is InviteStore.Msg.NameChanged -> copy(name = msg.text)
                is InviteStore.Msg.QueryChanged -> copy(query = msg.query)
                is InviteStore.Msg.CandidatesLoaded -> copy(
                    candidates = msg.candidates,
                    // Somebody who was blocked meanwhile, or got into the group, is not chosen any more.
                    selected = msg.candidates.filter { it.obstacle == null && it.peer.id in selected }.mapTo(LinkedHashSet()) { it.peer.id },
                )
                is InviteStore.Msg.SelectionChanged -> copy(selected = msg.selected)
                is InviteStore.Msg.RoomChanged -> copy(room = msg.room)
                is InviteStore.Msg.Working -> copy(working = msg.on)
            }
    }
}

internal val InviteStore.State.canFinish: Boolean
    get() = !working && if (isNew) GroupLimits.normalizeName(name) != null else selected.isNotEmpty()
