package com.yet1other.bit.domain.device

import kotlinx.coroutines.flow.StateFlow

/**
 * May the app show notifications. [Denied]: refused, or switched off in the system settings. Android 12 and older have
 * nothing to ask, so there it is [Granted] until switched off.
 */
enum class NotificationPermission {
    NotAsked,
    Granted,
    Denied,
}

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
