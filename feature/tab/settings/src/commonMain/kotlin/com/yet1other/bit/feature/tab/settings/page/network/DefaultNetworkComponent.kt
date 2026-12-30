package com.yet1other.bit.feature.tab.settings.page.network

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.feature.tab.settings.page.network.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.network.store.NetworkStore
import com.yet1other.bit.feature.tab.settings.page.network.store.NetworkStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class DefaultNetworkComponent(
    componentContext: ComponentContext,
    storeFactory: NetworkStoreFactory,
    backgroundWork: BackgroundWork,
    private val onOutput: (NetworkComponent.Output) -> Unit,
) : NetworkComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<NetworkComponent.Model> = store.asValue().map { it.toModel(backgroundWork.chosenByUser) }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                NetworkStore.Label.NotSaved -> Unit
            }
        }

    override fun onFixClicked() = store.accept(NetworkStore.Intent.Fix)

    override fun onBackgroundToggled() = store.accept(NetworkStore.Intent.ToggleBackground)

    override fun onBackClicked() = onOutput(NetworkComponent.Output.Back)
}

@Inject
internal class DefaultNetworkComponentFactory(
    private val storeFactory: NetworkStoreFactory,
    private val backgroundWork: BackgroundWork,
) : NetworkComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (NetworkComponent.Output) -> Unit,
    ): NetworkComponent = DefaultNetworkComponent(componentContext, storeFactory, backgroundWork, onOutput)
}
