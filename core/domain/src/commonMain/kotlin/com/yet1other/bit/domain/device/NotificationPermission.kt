package com.yet1other.bit.domain.device

/**
 * May the app show notifications. [Denied]: refused, or switched off in the system settings. Android 12 and older have
 * nothing to ask, so there it is [Granted] until switched off.
 */
enum class NotificationPermission {
    NotAsked,
    Granted,
    Denied,
}
