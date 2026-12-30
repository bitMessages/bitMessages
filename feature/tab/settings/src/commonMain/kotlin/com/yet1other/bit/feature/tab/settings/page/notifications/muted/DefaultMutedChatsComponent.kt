package com.yet1other.bit.feature.tab.settings.page.notifications.muted

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Output
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.mapper.title
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class DefaultMutedChatsComponent(
    componentContext: ComponentContext,
    storeFactory: MutedChatsStoreFactory,
    private val onOutput: (Output) -> Unit,
) : MutedChatsComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<MutedChatsComponent.Model> = store.asValue().map { it.toModel() }

    override val notices: Flow<Notice> =
        store.labels.map { label ->
            when (label) {
                is MutedChatsStore.Label.Unmuted -> Notice.Unmuted(label.chat.title)
                MutedChatsStore.Label.NotSaved -> Notice.NotSaved
            }
        }

    override fun onUnmuteClicked(chat: ChatId) = store.accept(MutedChatsStore.Intent.Unmute(chat))

    override fun onBackClicked() = onOutput(Output.Back)
}

@Inject
internal class DefaultMutedChatsComponentFactory(private val storeFactory: MutedChatsStoreFactory) :
    MutedChatsComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): MutedChatsComponent =
        DefaultMutedChatsComponent(componentContext, storeFactory, onOutput)
}
