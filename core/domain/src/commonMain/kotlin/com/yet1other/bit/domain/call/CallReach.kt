package com.yet1other.bit.domain.call

/** Whether somebody can be called now, and why not. */
enum class CallReach {
    /** This build has no calls: nothing of them is shown. */
    Off,
    Ready,

    /** Calls go straight from phone to phone, and theirs is not near. */
    NotInRange,
    MeshOff,

    /** Their app does not know calls yet, or their phone cannot make them. */
    TheyCannot,
    ThisPhoneCannot,
}
