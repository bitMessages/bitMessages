package com.yet1other.bit.domain.call.live

/** Why the Live call ended for this phone without the user. */
enum class LiveCallEnd {
    /** Another app, or a phone call, took the sound. */
    SoundTaken,
    MeshOff,
}
