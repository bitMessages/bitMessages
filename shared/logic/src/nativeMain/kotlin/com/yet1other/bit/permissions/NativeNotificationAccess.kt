package com.yet1other.bit.permissions

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnResume
import com.yet1other.bit.domain.device.NotificationAccess
import dev.brewkits.grant.GrantFactory
import kotlinx.coroutines.MainScope

/**
 * The notification permission on iOS, through Grant (ADR-056). Read again each time the app becomes active. The system
 * decides what the lock screen shows ("Show Previews"), so the app has no switch for it. Main thread.
 */
fun nativeNotificationAccess(lifecycle: Lifecycle): NotificationAccess {
    val grants = GrantFactory.create(null)
    val access =
        GrantNotificationAccess(
            grants = grants,
            controlsLockScreenText = false,
            enabledInSystem = { true },
            openSystemSettings = grants::openSettings,
            scope = MainScope(),
        )
    lifecycle.doOnResume(block = access::refresh)
    return access
}
