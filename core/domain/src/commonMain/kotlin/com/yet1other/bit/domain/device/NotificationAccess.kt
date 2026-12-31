package com.yet1other.bit.domain.device

import kotlinx.coroutines.flow.StateFlow

/** Asks for and reports the permission to notify (ADR-058). Without it the app works; it only stays silent. */
interface NotificationAccess {
    val permission: StateFlow<NotificationPermission>

    /**
     * True where the app itself decides what a locked phone shows (Android). False on iPhone, where "Show Previews" in
     * the system settings decides.
     */
    val controlsLockScreenText: Boolean

    /** Shows the system prompt when the system still allows one, and returns the result. */
    suspend fun request(): NotificationPermission

    /** Opens this app's notifications in the system settings. */
    fun openSettings()
}
