package com.yet1other.bit.feature.tab.settings.page.notifications

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.feature.tab.settings.page.notifications.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStore
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStoreFactory
import dev.zacsweers.metro.Inject

/** Messages and the lock screen text. Groups and Reactions are not shown, so their intents do nothing. */
internal class DefaultNotificationsComponent(
    componentContext: ComponentContext,
    storeFactory: NotificationsStoreFactory,
    private val access: NotificationAccess,
    private val onOutput: (NotificationsComponent.Output) -> Unit,
) : NotificationsComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<NotificationsComponent.Model> =
        store.asValue().map { it.toModel(access.controlsLockScreenText) }

    override fun onAllowClicked() = store.accept(NotificationsStore.Intent.Allow)

    override fun onMessagesToggled() = store.accept(NotificationsStore.Intent.ToggleMessages)

    override fun onGroupsToggled() = Unit

    override fun onReactionsToggled() = Unit

    override fun onTextOnLockScreenToggled() = store.accept(NotificationsStore.Intent.ToggleTextOnLockScreen)

    override fun onSystemSettingsClicked() = access.openSettings()

    override fun onBackClicked() = onOutput(NotificationsComponent.Output.Back)
}

@Inject
internal class DefaultNotificationsComponentFactory(
    private val storeFactory: NotificationsStoreFactory,
    private val access: NotificationAccess,
) : NotificationsComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (NotificationsComponent.Output) -> Unit,
    ): NotificationsComponent = DefaultNotificationsComponent(componentContext, storeFactory, access, onOutput)
}
