package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.feature.tab.settings.page.notifications.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStore
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

internal class DefaultNotificationsComponent(
    componentContext: ComponentContext,
    storeFactory: NotificationsStoreFactory,
    private val mutedChats: MutedChatsComponent.Factory,
    private val access: NotificationAccess,
    private val onOutput: (NotificationsComponent.Output) -> Unit,
) : NotificationsComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<NotificationsComponent.Model> =
        store.asValue().map { it.toModel(access.controlsLockScreenText) }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                NotificationsStore.Label.NotSaved -> Unit
            }
        }

    override val pageSlot: Value<ChildSlot<*, MutedChatsComponent>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = { config, context ->
                when (config) {
                    PageConfig.MutedChats ->
                        mutedChats(context) { output ->
                            when (output) {
                                MutedChatsComponent.Output.Back -> pageNavigation.dismiss()
                            }
                        }
                }
            },
        )

    override fun onAllowClicked() = store.accept(NotificationsStore.Intent.Allow)

    override fun onMessagesToggled() = store.accept(NotificationsStore.Intent.ToggleMessages)

    override fun onMutedChatsClicked() = pageNavigation.activate(PageConfig.MutedChats)

    override fun onTextOnLockScreenToggled() = store.accept(NotificationsStore.Intent.ToggleTextOnLockScreen)

    override fun onSystemSettingsClicked() = access.openSettings()

    override fun onBackClicked() = onOutput(NotificationsComponent.Output.Back)

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object MutedChats : PageConfig
    }
}

@Inject
internal class DefaultNotificationsComponentFactory(
    private val storeFactory: NotificationsStoreFactory,
    private val mutedChats: MutedChatsComponent.Factory,
    private val access: NotificationAccess,
) : NotificationsComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (NotificationsComponent.Output) -> Unit,
    ): NotificationsComponent =
        DefaultNotificationsComponent(componentContext, storeFactory, mutedChats, access, onOutput)
}
