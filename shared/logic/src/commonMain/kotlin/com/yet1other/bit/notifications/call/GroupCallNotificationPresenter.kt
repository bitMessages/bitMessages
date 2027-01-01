package com.yet1other.bit.notifications.call

import com.yet1other.bit.domain.chat.model.ChatId

/** Says outside the app that somebody started a call in a group, without a sound. One per platform; main thread. */
interface GroupCallNotificationPresenter {
    /** [host]: who started it, as the notifications of their messages say it. A tap opens the [chat]. */
    suspend fun show(chat: ChatId, group: String, host: String)

    fun clear(chat: ChatId)

    /** Also what an earlier process showed. */
    fun clearAll()
}
