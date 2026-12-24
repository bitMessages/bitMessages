package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.ChatId
import kotlin.time.Instant

/** What the notification of one chat shows (ADR-058). There is one per chat; a new message replaces it. */
data class MessageNotification(
    val chat: ChatId,
    /** Who wrote: the chat's name as the list shows it, "Alex #3F2A" or the code alone. */
    val name: String,
    /** The newest message, or null when it may not be shown now: [label] stands in its place. */
    val text: String?,
    /** "New message": in place of the text here, and on a lock screen that hides it. */
    val label: String,
    /** The user lets the text show while the phone is locked. */
    val textOnLockScreen: Boolean,
    /** Messages not read yet in this chat. */
    val unread: Int,
    val at: Instant,
    /** False: only what is shown changed, so no sound and no banner. */
    val alert: Boolean,
) {
    /** Logs never print who writes or what. */
    override fun toString(): String = "MessageNotification(***)"
}

/** Draws notifications: `NotificationManager` on Android, `UNUserNotificationCenter` on iOS. Decides nothing. */
interface MessageNotificationPresenter {
    fun show(notification: MessageNotification)

    fun clear(chat: ChatId)

    /** The chats with a notification on the phone now, also from an earlier process. One the user swiped away is not there. */
    suspend fun shown(): Set<ChatId>
}
