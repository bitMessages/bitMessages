package com.yet1other.bit.feature.tab.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.people.mapper.toModel
import com.yet1other.bit.feature.tab.people.store.PeopleStoreFactory
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * The people in the area and those seen before. No search here yet, the QR codes come with pairing (M5), and there is
 * no refresh: the Model hides them, and their intents do nothing.
 */
internal class DefaultPeopleComponent(
    componentContext: ComponentContext,
    storeFactory: PeopleStoreFactory,
    private val wallClock: WallClock,
    private val onOutput: (PeopleComponent.Output) -> Unit,
) : PeopleComponent, ComponentContext by componentContext {

    // Retained across configuration changes (instanceKeeper) and disposed with the component.
    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone
        get() = TimeZone.currentSystemDefault()

    override val model: Value<PeopleComponent.Model> =
        store.asValue().map { it.toModel(zone, Instant.fromEpochMilliseconds(wallClock.nowEpochMs())) }

    override fun onSearchChanged(query: String) = Unit

    override fun onPersonClicked(chat: ChatId) = onOutput(PeopleComponent.Output.OpenProfile(chat))

    override fun onMyQrCodeClicked() = Unit

    override fun onScanQrCodeClicked() = Unit

    override fun onRefresh() = Unit
}

@Inject
internal class DefaultPeopleComponentFactory(
    private val storeFactory: PeopleStoreFactory,
    private val wallClock: WallClock,
) : PeopleComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (PeopleComponent.Output) -> Unit,
    ): PeopleComponent = DefaultPeopleComponent(componentContext, storeFactory, wallClock, onOutput)
}
