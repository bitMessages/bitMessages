package com.yet1other.bit.mesh.live

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The Live call at the router: one phone speaks, and everybody near who wants to can hear it. There is no host. Every
 * phone finds out for itself whose turn it is, and passes the sound on to neighbors that asked for it. Nothing here
 * suspends, and any thread may call it.
 */
interface LivePackets {
    val floor: StateFlow<LiveFloor>

    /** The sound of the talk on the floor, each piece once; only while this phone listens. */
    val sounds: Flow<LiveSound>

    /** Asks the neighbors for the sound, now and of every later talk, or stops. Off at first. */
    fun listen(on: Boolean)

    /** Takes the floor. [floor] tells whether that worked: not while somebody else has it, or before its time. */
    fun start()

    /** The next 60 ms of talk [id], our own. Goes nowhere when nobody listens or the talk is over. */
    fun say(id: Long, sound: ByteArray)

    fun end(id: Long)

    /** Of a router that cannot sign. */
    object None : LivePackets {
        override val floor = MutableStateFlow(LiveFloor())
        override val sounds: Flow<LiveSound> = emptyFlow()

        override fun listen(on: Boolean) = Unit

        override fun start() = Unit

        override fun say(id: Long, sound: ByteArray) = Unit

        override fun end(id: Long) = Unit
    }
}
