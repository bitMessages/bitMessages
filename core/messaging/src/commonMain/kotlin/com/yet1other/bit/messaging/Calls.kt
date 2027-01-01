package com.yet1other.bit.messaging

import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.messaging.call.model.CallNow
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.StateFlow

/** Calls over the direct link to another phone (ADR-047, ADR-065). One for the process, over every run. */
interface Calls {
    val support: StateFlow<CallSupport>

    /** Everybody at the other end of their own proven link; true: their app can take a call. Nobody blocked. */
    val near: StateFlow<Map<PeerId, Boolean>>

    /** The call of this phone, also for a moment after its end; null: none. */
    val call: StateFlow<CallNow?>

    /** How loud the others are now, 0 to 1. Changes many times a second. */
    val loudness: StateFlow<Float>

    /** Rings at [peer]. False: this phone cannot, the peer is not in [near] with true, or there is a call. */
    suspend fun call(peer: PeerId): Boolean

    fun accept()

    /** Declines a call that rings here, gives up one that rings there, ends one that goes on. */
    fun hangUp()

    fun mute(on: Boolean)

    fun speaker(on: Boolean)

    /** "Yes, still talking". */
    fun goOn()

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
