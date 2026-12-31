package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.model.ChatId

/** Draws notifications: `NotificationManager` on Android, `UNUserNotificationCenter` on iOS. Decides nothing. */
interface MessageNotificationPresenter {
    /**
     * Before the notifications are drawn, each time: what the platform has to read for them, so that [show] need not
     * wait for anything.
     */
    suspend fun prepare() = Unit

    /** [done]: the system has it. On any thread. */
    fun show(notification: MessageNotification, done: () -> Unit = {})

    fun clear(chat: ChatId)

    /** The erasing of a wipe has started: nothing is posted any more by an earlier [clear]. */
    fun stop() = Unit

    /**
     * The chats with a notification on the phone now, also from an earlier process. One the user swiped away is not
     * there.
     */
    suspend fun shown(): Set<ChatId>

    /** False when the user lets this phone never show the text of a notification (iOS, "Show Previews: Never"). */
    suspend fun showsText(): Boolean = true
}
