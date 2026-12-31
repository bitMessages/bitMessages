package com.yet1other.bit.feature.tab.chats.page.archive

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent.Output
import com.yet1other.bit.feature.tab.chats.page.archive.mapper.toModel
import com.yet1other.bit.feature.tab.chats.page.archive.store.ArchiveStore
import com.yet1other.bit.feature.tab.chats.page.archive.store.ArchiveStoreFactory
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone

/** The Archived page: the archived chats, Unarchive and Mute. Back and opening a chat go to the parent. */
internal class DefaultArchiveComponent(
    componentContext: ComponentContext,
    storeFactory: ArchiveStoreFactory,
    private val onOutput: (Output) -> Unit,
) : ArchiveComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone
        get() = TimeZone.currentSystemDefault()

    override val model: Value<ArchiveComponent.Model> = store.asValue().map { it.toModel(zone, Clock.System.now()) }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                ArchiveStore.Label.NotSaved -> Unit
            }
        }

    override fun onChatClicked(id: ChatId) = onOutput(Output.OpenChat(id))

    override fun onChatAction(id: ChatId, action: ArchiveComponent.Action) =
        store.accept(ArchiveStore.Intent.Act(id, action))

    override fun onBackClicked() = onOutput(Output.Back)
}

@Inject
internal class DefaultArchiveComponentFactory(
    private val storeFactory: ArchiveStoreFactory,
) : ArchiveComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ArchiveComponent =
        DefaultArchiveComponent(componentContext, storeFactory, onOutput)
}
