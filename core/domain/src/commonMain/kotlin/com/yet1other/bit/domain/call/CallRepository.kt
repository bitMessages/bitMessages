package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Calls over the direct link to another phone (ADR-047, ADR-065). */
interface CallRepository {
    val around: Flow<CallsAround>

    /** The call now, also once it is over and until [dismiss]; null: none. */
    val call: Flow<Call?>

    /** How loud the others are now, 0 to 1. Changes many times a second. */
    val loudness: StateFlow<Float>

    /** Rings at [peer]. False: not [CallReach.Ready], or there is a call. Needs the microphone. */
    suspend fun call(peer: PeerId): Boolean

    /** Needs the microphone. */
    fun accept()

    /** Declines a call that rings here, gives up one that rings there, ends one that goes on. */
    fun hangUp()

    fun mute(on: Boolean)

    fun speaker(on: Boolean)

    /** The answer to [CallStage.Talking.asksToGoOn]. */
    fun goOn()

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
