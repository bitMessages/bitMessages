package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlin.time.Instant

/** What the notification of one chat shows (ADR-058). There is one per chat; a new message replaces it. */
data class MessageNotification(
    val chat: ChatId,
    /**
     * Who wrote: the chat's name as the list shows it, "Alex #3F2A" or the code alone. In a group "Sam · Camp B", and
     * the group alone when nobody wrote what is shown.
     */
    val name: String,
    /**
     * The newest message, or the words for an invitation to a group, or null when it may not be shown now: [label]
     * stands in its place.
     */
    val text: String?,
    /** An open invitation to a group: its [name] is what somebody called the group, so [label] says what this is. */
    val invitation: Boolean,
    val labels: HiddenLabels,
    /** The user lets the text show while the phone is locked. */
    val textOnLockScreen: Boolean,
    /**
     * The message in [text]: "Reply" and "Mark as read" are offered, and read up to it. Null: neither is, because the
     * notification shows no message to answer, or you are not in the group any more.
     */
    val answers: MessageKey?,
    val actions: ActionLabels,
    /** "Not sent": the last reply from this notification, shown with [text] until the chat is read. */
    val notSent: String?,
    /** Messages not read yet in this chat. */
    val unread: Int,
    val at: Instant,
    /** False: only what is shown changed, so no sound and no banner. */
    val alert: Boolean,
) {
    /** In place of the text here, and on a lock screen that hides it. */
    val label: String
        get() = if (invitation) labels.invitation else labels.message

    /** Logs never print who writes or what. */
    override fun toString(): String = "MessageNotification(***)"
}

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
