package com.yet1other.bit.feature.call.start

import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.feature.call.question.CallQuestion

/** What is different from one kind of call to another on the way from the tap to the call. */
internal interface CallStarter {
    val with: OngoingCall.With

    /** False: the user only listens at first. */
    val needsMicrophone: Boolean
        get() = true

    /** Why there can be no call now; null when there can. */
    suspend fun reason(): CallQuestion?

    /** The call goes on already, without this phone. */
    suspend fun joins(): Boolean

    /** What the user should know before it starts. */
    suspend fun question(): CallQuestion?

    /** False: something changed since [reason]. */
    suspend fun start(): Boolean
}
