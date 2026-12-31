package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.model.ChatId

/** What the notifications hear about an action ([MessageNotifier]). */
internal interface AnsweredNotifications {
    /** A reply is stored in [chat]. */
    fun sent(chat: ChatId)

    /**
     * A reply to [chat] was not sent. [kept]: its text is in the composer. Returns when the notification says so, or
     * after a while.
     */
    suspend fun notSent(chat: ChatId, kept: Boolean)

    /** Nothing changed: the notification of [chat] has to stand as it was. Returns when it does, or after a while. */
    suspend fun drawAgain(chat: ChatId)

    /** The app over the database ends: the notifications go, and none comes any more. */
    fun end()
}
