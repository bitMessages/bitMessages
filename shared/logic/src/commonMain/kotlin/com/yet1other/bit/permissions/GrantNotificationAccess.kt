package com.yet1other.bit.permissions

import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantManager
import dev.brewkits.grant.GrantStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The permission to show notifications through Grant (ADR-056, ADR-058), the same code on Android and iOS.
 *
 * [enabledInSystem] is false when the user turned the app's notifications off in the system settings. Android before 13
 * has no permission, so Grant reads it as granted there and only this tells.
 *
 * Read like [GrantBluetoothAccess]: at once in the constructor, then by [refresh] when the app comes back to the front.
 */
internal class GrantNotificationAccess(
    private val grants: GrantManager,
    override val controlsLockScreenText: Boolean,
    private val enabledInSystem: () -> Boolean,
    private val openSystemSettings: () -> Unit,
    private val scope: CoroutineScope,
) : NotificationAccess {
    private val state = MutableStateFlow(NotificationPermission.NotAsked)

    override val permission: StateFlow<NotificationPermission> = state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.value = read() }
    }

    override suspend fun request(): NotificationPermission {
        if (grants.checkStatus(AppGrant.NOTIFICATION) !in GRANTED) grants.request(AppGrant.NOTIFICATION)
        return read().also { state.value = it }
    }

    override fun openSettings() = openSystemSettings()

    private suspend fun read(): NotificationPermission =
        when (grants.checkStatus(AppGrant.NOTIFICATION)) {
            // Partial is iOS's provisional authorization: notifications are shown, quietly.
            in GRANTED -> if (enabledInSystem()) NotificationPermission.Granted else NotificationPermission.Denied
            GrantStatus.DENIED,
            GrantStatus.DENIED_ALWAYS -> NotificationPermission.Denied
            else -> NotificationPermission.NotAsked
        }

    private companion object {
        val GRANTED = setOf(GrantStatus.GRANTED, GrantStatus.PARTIAL_GRANTED)
    }
}
