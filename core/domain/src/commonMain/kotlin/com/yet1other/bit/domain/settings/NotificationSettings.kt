package com.yet1other.bit.domain.settings

import kotlinx.coroutines.flow.Flow

/**
 * What the user chose on the Notifications page (C10, ADR-058). Every notification is made on this phone. Groups and
 * reactions get their switches with the code that notifies about them.
 */
interface NotificationSettingsRepository {
    /** A message in a private chat makes a notification. On by default. */
    val messages: Flow<Boolean>

    suspend fun setMessages(on: Boolean)

    /** The text of a message may show while the phone is locked. Off by default: "Sam: New message". */
    val textOnLockScreen: Flow<Boolean>

    suspend fun setTextOnLockScreen(on: Boolean)
}
