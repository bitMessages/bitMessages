package com.yet1other.bit.feature.groups.name

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Notice
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Output
import com.yet1other.bit.feature.groups.name.mapper.toModel
import com.yet1other.bit.feature.groups.name.store.GroupNameStore
import com.yet1other.bit.feature.groups.name.store.GroupNameStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** Keeps nothing itself: the owner of the steps does, and makes this one with what it kept. */
internal class DefaultGroupNameComponent(
    componentContext: ComponentContext,
    storeFactory: GroupNameStoreFactory,
    people: Set<PeerId>,
    name: String,
    avatar: Avatar,
    private val onOutput: (Output) -> Unit,
) : GroupNameComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(people, name, avatar) }

    override val model: Value<GroupNameComponent.Model> = store.asValue().map { it.toModel() }

    override val notices: Flow<Notice> =
        store.labels.mapNotNull { label ->
            when (label) {
                GroupNameStore.Label.NotSaved -> Notice.NotSaved
                GroupNameStore.Label.NotPossible -> Notice.NotPossible
                else -> null
            }
        }

    /** The sheet went down while the group was being made. */
    private var closed = false

    private val holdBack = BackCallback(isEnabled = false) {}

    init {
        backHandler.register(holdBack)
        store.asValue().subscribe(lifecycle) { holdBack.isEnabled = it.working }
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    is GroupNameStore.Label.NameChanged -> onOutput(Output.NameChanged(label.name))
                    is GroupNameStore.Label.Created -> onOutput(Output.Created(label.chat))
                    GroupNameStore.Label.NotSaved,
                    GroupNameStore.Label.NotPossible -> if (closed) onOutput(Output.NotMade) // Else a notice.
                }
            }
        }
    }

    override fun onNameChanged(text: String) = store.accept(GroupNameStore.Intent.ChangeName(text))

    override fun onAvatarClicked() {
        if (!store.state.working) onOutput(Output.ChooseAvatar)
    }

    override fun onAvatarChosen(avatar: Avatar) = store.accept(GroupNameStore.Intent.ChangeAvatar(avatar))

    override fun onCreateClicked() = store.accept(GroupNameStore.Intent.Create)

    override fun onBackClicked() {
        if (!store.state.working) onOutput(Output.Back)
    }

    override fun onCloseClicked() {
        if (store.state.working) closed = true else onOutput(Output.Closed)
    }
}

@Inject
internal class DefaultGroupNameComponentFactory(private val storeFactory: GroupNameStoreFactory) :
    GroupNameComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        people: Set<PeerId>,
        name: String,
        avatar: Avatar,
        onOutput: (Output) -> Unit,
    ): GroupNameComponent = DefaultGroupNameComponent(componentContext, storeFactory, people, name, avatar, onOutput)
}
