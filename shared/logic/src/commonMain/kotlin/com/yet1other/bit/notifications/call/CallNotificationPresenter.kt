package com.yet1other.bit.notifications.call

/** Says outside the app that somebody calls. One implementation per platform; main thread. */
interface CallNotificationPresenter {
    /**
     * [name]: who calls, as the notifications of their messages say it. Rings until [clear] or the end of the offer.
     */
    suspend fun show(name: String)

    fun clear()
}
