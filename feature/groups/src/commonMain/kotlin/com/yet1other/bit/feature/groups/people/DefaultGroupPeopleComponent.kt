package com.yet1other.bit.feature.groups.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Notice
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Output
import com.yet1other.bit.feature.groups.people.mapper.toModel
import com.yet1other.bit.feature.groups.people.store.GroupPeopleStore
import com.yet1other.bit.feature.groups.people.store.GroupPeopleStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.serialization.builtins.SetSerializer
import kotlin.time.Clock

internal class DefaultGroupPeopleComponent(
    componentContext: ComponentContext,
    storeFactory: GroupPeopleStoreFactory,
    group: ChatId?,
    chosen: Set<PeerId>,
    private val onOutput: (Output) -> Unit,
) : GroupPeopleComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(group, stateKeeper.consume(KEY, Ids) ?: chosen) }
    private val zone = TimeZone.currentSystemDefault()

    override val model: Value<GroupPeopleComponent.Model> = store.asValue().map { it.toModel(zone, Clock.System.now()) }

    override val notices: Flow<Notice> = store.labels.mapNotNull { label ->
        when (label) {
            GroupPeopleStore.Label.NotSaved -> Notice.NotSaved
            GroupPeopleStore.Label.NotPossible -> Notice.NotPossible
            else -> null
        }
    }

    init {
        stateKeeper.register(KEY, Ids) { store.state.chosen }
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    is GroupPeopleStore.Label.ChosenChanged -> onOutput(Output.ChosenChanged(label.people))
                    GroupPeopleStore.Label.Next -> onOutput(Output.Next)
                    is GroupPeopleStore.Label.Invited -> onOutput(Output.Invited(label.people))
                    GroupPeopleStore.Label.NotSaved, GroupPeopleStore.Label.NotPossible -> Unit // Go out as notices.
                }
            }
        }
    }

    override fun onQueryChanged(query: String) = store.accept(GroupPeopleStore.Intent.ChangeQuery(query))

    override fun onPersonClicked(id: PeerId) = store.accept(GroupPeopleStore.Intent.Toggle(id))

    override fun onDoneClicked() = store.accept(GroupPeopleStore.Intent.Finish)

    override fun onCloseClicked() = onOutput(Output.Closed)

    private companion object {
        const val KEY = "chosen"
        val Ids = SetSerializer(PeerId.serializer())
    }
}

@Inject
internal class DefaultGroupPeopleComponentFactory(private val storeFactory: GroupPeopleStoreFactory) : GroupPeopleComponent.Factory {
    override fun invoke(componentContext: ComponentContext, group: ChatId?, chosen: Set<PeerId>, onOutput: (Output) -> Unit): GroupPeopleComponent =
        DefaultGroupPeopleComponent(componentContext, storeFactory, group, chosen, onOutput)
}
