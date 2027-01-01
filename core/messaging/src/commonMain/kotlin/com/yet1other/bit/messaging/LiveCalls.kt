package com.yet1other.bit.messaging

import com.yet1other.bit.messaging.call.model.LiveCallNow
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The Live call, which nobody hosts (ADR-065 §4). One for the process, over every run. */
interface LiveCalls {
    /** Null: the user does not listen. */
    val call: StateFlow<LiveCallNow?>

    /** Who speaks now, whether the user listens or not; null also while this phone speaks. */
    val whoSpeaks: Flow<PeerId?>

    val loudness: StateFlow<Float>

    /** The user listens from now on. False: another call goes on, or the mesh is off. */
    fun open(): Boolean

    fun leave()

    fun talk()

    fun stop()

    fun mute(peer: PeerId, on: Boolean)

    /** The loudspeaker, or the earpiece. */
    fun speaker(on: Boolean)

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
