package com.yet1other.bit.domain.call.live

import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow

/** The Live call: one speaks, and everybody nearby who listens can hear it. Open and signed, as the texts of Live. */
interface LiveCallRepository {
    /** The Live call while the user listens; null: they don't. */
    val call: Flow<LiveCall?>

    /** Who speaks in Live now, also when the user does not listen. This phone is not told as a speaker. */
    val whoSpeaks: Flow<PeerId?>

    /** How loud the one who is heard speaks, this phone too: 0 is silence, 1 is a loud voice. */
    val loudness: Flow<Float>

    /** The user has read what it means to speak here: everybody nearby hears it, and can record it. */
    val isWarned: Flow<Boolean>

    suspend fun setWarned()

    /** The user listens from now on. False: there is another call, or the mesh is off. */
    fun open(): Boolean

    fun leave()

    /** Takes the floor when nobody has it. Needs the microphone. */
    fun talk()

    /** Ends the user's turn. */
    fun stop()

    /** Only for this phone, until the app ends. */
    fun mute(peer: PeerId, on: Boolean)

    fun speaker(on: Boolean)

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
