package com.yet1other.bit.feature.tab.settings.page.notifications.mapper

import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.store.NotificationsStore

internal fun NotificationsStore.State.toModel(controlsLockScreenText: Boolean) =
    NotificationsComponent.Model(
        allowed = permission == NotificationPermission.Granted,
        messages = messages,
        muted = muted,
        textOnLockScreen = textOnLockScreen.takeIf { controlsLockScreenText },
    )
