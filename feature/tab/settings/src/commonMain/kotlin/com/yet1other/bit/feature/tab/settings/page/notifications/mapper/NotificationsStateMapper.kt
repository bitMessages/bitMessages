package com.yet1other.bit.feature.tab.settings.page.notifications.mapper

import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStore

/** No Groups row until groups exist (M6), no Reactions row until a reaction notifies. */
internal fun NotificationsStore.State.toModel(controlsLockScreenText: Boolean) = NotificationsComponent.Model(
    allowed = permission == NotificationPermission.Granted,
    messages = messages,
    groups = null,
    reactions = null,
    textOnLockScreen = textOnLockScreen.takeIf { controlsLockScreenText },
    canOpenSystemSettings = true,
)
