package com.yet1other.bit.notifications.call

/** Rings while the page of an incoming call is in front of the user, as loud as the phone lets calls ring. */
interface CallRinger {
    fun start()

    fun stop()
}
