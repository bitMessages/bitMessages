package com.yet1other.bit.feature.groups.people.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.peer.model.PeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@Inject
internal class GroupPeopleStoreFactory(private val storeFactory: StoreFactory, private val groups: GroupRepository) {

    /**
     * [group]: null for a new one. [chosen]: who of them still can be in it is asked anew, as
     * [GroupPeopleStore.State.candidates] come.
     */
    fun create(group: ChatId?, chosen: Set<PeerId>): GroupPeopleStore =
        object :
            GroupPeopleStore,
            Store<GroupPeopleStore.Intent, GroupPeopleStore.State, GroupPeopleStore.Label> by storeFactory.create(
                name = "GroupPeopleStore",
                initialState =
                    GroupPeopleStore.State(
                        isNew = group == null,
                        chosen = chosen,
                        room = if (group == null) GroupLimits.MAX_MEMBERS - 1 else 0,
                    ),
                bootstrapper = SimpleBootstrapper(GroupPeopleStore.Action.Observe),
                executorFactory = { ExecutorImpl(group) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val group: ChatId?) :
        CoroutineExecutor<
            GroupPeopleStore.Intent,
            GroupPeopleStore.Action,
            GroupPeopleStore.State,
            GroupPeopleStore.Msg,
            GroupPeopleStore.Label,
        >() {

        override fun executeAction(action: GroupPeopleStore.Action) {
            when (action) {
                GroupPeopleStore.Action.Observe -> {
                    scope.launch { groups.candidates(group).collect(::show) }
                    if (group != null)
                        scope.launch {
                            groups.group(group).filterNotNull().collect {
                                dispatch(
                                    GroupPeopleStore.Msg.RoomChanged(
                                        (GroupLimits.MAX_MEMBERS - it.summary.members).coerceAtLeast(0),
                                    ),
                                )
                            }
                        }
                }
            }
        }

        private fun show(candidates: List<GroupCandidate>) {
            val people = candidates.filterNot { it.peer.blocked || it.obstacle == GroupCandidate.Obstacle.AlreadyIn }
            dispatch(GroupPeopleStore.Msg.CandidatesLoaded(people))
            // Somebody who was blocked meanwhile, or got into the group, is not chosen any more.
            val free = people.filter { it.obstacle == null }.mapTo(HashSet()) { it.peer.id }
            choose(state().chosen.filterTo(LinkedHashSet()) { it in free })
        }

        override fun executeIntent(intent: GroupPeopleStore.Intent) {
            if (state().working) return
            when (intent) {
                is GroupPeopleStore.Intent.ChangeQuery -> dispatch(GroupPeopleStore.Msg.QueryChanged(intent.query))
                is GroupPeopleStore.Intent.Toggle -> toggle(intent.id)
                GroupPeopleStore.Intent.Finish -> if (state().canFinish) finish()
            }
        }

        private fun toggle(id: PeerId) {
            val state = state()
            when {
                id in state.chosen -> choose(state.chosen - id)
                state.chosen.size < state.room &&
                    state.candidates.orEmpty().any { it.peer.id == id && it.obstacle == null } ->
                    choose(state.chosen + id)
            }
        }

        private fun choose(people: Set<PeerId>) {
            if (people == state().chosen) return
            dispatch(GroupPeopleStore.Msg.ChosenChanged(people))
            publish(GroupPeopleStore.Label.ChosenChanged(people))
        }

        private fun finish() {
            if (group == null) {
                // The next step has no search: Back from it finds everybody again.
                dispatch(GroupPeopleStore.Msg.QueryChanged(""))
                publish(GroupPeopleStore.Label.Next)
                return
            }
            val state = state()
            val names =
                state.chosen.mapNotNull { id ->
                    state.candidates.orEmpty().firstOrNull { it.peer.id == id }?.peer?.name
                }
            dispatch(GroupPeopleStore.Msg.Working(true))
            scope.launch {
                val label =
                    when (groups.add(group, state.chosen)) {
                        GroupChangeResult.Done -> GroupPeopleStore.Label.Invited(names)
                        GroupChangeResult.Invalid,
                        GroupChangeResult.NotAllowed -> GroupPeopleStore.Label.NotPossible
                        GroupChangeResult.NotStored -> GroupPeopleStore.Label.NotSaved
                    }
                // Invited: the sheet goes, and a second tap on the way must not do it again.
                if (label !is GroupPeopleStore.Label.Invited) dispatch(GroupPeopleStore.Msg.Working(false))
                publish(label)
            }
        }
    }

    private object ReducerImpl : Reducer<GroupPeopleStore.State, GroupPeopleStore.Msg> {
        override fun GroupPeopleStore.State.reduce(msg: GroupPeopleStore.Msg): GroupPeopleStore.State =
            when (msg) {
                is GroupPeopleStore.Msg.QueryChanged -> copy(query = msg.query)
                is GroupPeopleStore.Msg.CandidatesLoaded ->
                    copy(
                        candidates = msg.candidates,
                        met = msg.candidates.filter { it.reachable }.mapTo(met.toHashSet()) { it.peer.id },
                    )
                is GroupPeopleStore.Msg.ChosenChanged -> copy(chosen = msg.chosen)
                is GroupPeopleStore.Msg.RoomChanged -> copy(room = msg.room)
                is GroupPeopleStore.Msg.Working -> copy(working = msg.on)
            }
    }
}
