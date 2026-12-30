package com.yet1other.bit.feature.groups.name.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.groups.ByteLimit
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Hint
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

@Inject
internal class GroupNameStoreFactory(private val storeFactory: StoreFactory, private val groups: GroupRepository) {

    fun create(people: Set<PeerId>, name: String, avatar: Avatar): GroupNameStore =
        object :
            GroupNameStore,
            Store<GroupNameStore.Intent, GroupNameStore.State, GroupNameStore.Label> by storeFactory.create(
                name = "GroupNameStore",
                initialState = GroupNameStore.State(name = name, avatar = avatar),
                bootstrapper = SimpleBootstrapper(GroupNameStore.Action.Observe),
                executorFactory = { ExecutorImpl(people) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val chosen: Set<PeerId>) :
        CoroutineExecutor<
            GroupNameStore.Intent,
            GroupNameStore.Action,
            GroupNameStore.State,
            GroupNameStore.Msg,
            GroupNameStore.Label,
        >() {

        override fun executeAction(action: GroupNameStore.Action) {
            when (action) {
                GroupNameStore.Action.Observe -> scope.launch { groups.candidates(null).collect(::show) }
            }
        }

        /** Somebody who was blocked meanwhile gets no invitation. */
        private fun show(candidates: List<GroupCandidate>) {
            val free = candidates.filter { it.obstacle == null && !it.peer.blocked }.associateBy { it.peer.id }
            dispatch(GroupNameStore.Msg.PeopleLoaded(chosen.mapNotNull { free[it]?.peer }))
        }

        override fun executeIntent(intent: GroupNameStore.Intent) {
            if (state().working) return
            when (intent) {
                is GroupNameStore.Intent.ChangeName -> {
                    val name = ByteLimit.fit(intent.text, GroupLimits.MAX_NAME_BYTES)
                    dispatch(
                        GroupNameStore.Msg.NameChanged(name, if (name == intent.text) Hint.Usual else Hint.Longest),
                    )
                    publish(GroupNameStore.Label.NameChanged(name))
                }
                is GroupNameStore.Intent.ChangeAvatar -> dispatch(GroupNameStore.Msg.AvatarChanged(intent.avatar))
                GroupNameStore.Intent.Create -> create()
            }
        }

        private fun create() {
            val state = state()
            val people = state.people ?: return
            if (GroupLimits.normalizeName(state.name) == null) return dispatch(GroupNameStore.Msg.NameMissing)
            // A group starts with somebody; without anybody left it would be made for you alone.
            if (people.isEmpty()) return publish(GroupNameStore.Label.NotPossible)
            dispatch(GroupNameStore.Msg.Working(true))
            scope.launch {
                val label =
                    when (val made = groups.create(state.name, state.avatar, people.mapTo(LinkedHashSet()) { it.id })) {
                        is CreateGroupResult.Created -> GroupNameStore.Label.Created(made.chat)
                        CreateGroupResult.Invalid -> GroupNameStore.Label.NotPossible
                        CreateGroupResult.NotStored -> GroupNameStore.Label.NotSaved
                    }
                // Created: the sheet goes, and a second tap on the way must not make another group.
                if (label !is GroupNameStore.Label.Created) dispatch(GroupNameStore.Msg.Working(false))
                publish(label)
            }
        }
    }

    private object ReducerImpl : Reducer<GroupNameStore.State, GroupNameStore.Msg> {
        override fun GroupNameStore.State.reduce(msg: GroupNameStore.Msg): GroupNameStore.State =
            when (msg) {
                is GroupNameStore.Msg.NameChanged -> copy(name = msg.name, hint = msg.hint)
                GroupNameStore.Msg.NameMissing -> copy(hint = Hint.Missing)
                is GroupNameStore.Msg.AvatarChanged -> copy(avatar = msg.avatar)
                is GroupNameStore.Msg.PeopleLoaded -> copy(people = msg.people)
                is GroupNameStore.Msg.Working -> copy(working = msg.on)
            }
    }
}
