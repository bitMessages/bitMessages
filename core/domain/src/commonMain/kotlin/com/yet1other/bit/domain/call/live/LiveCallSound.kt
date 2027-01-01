package com.yet1other.bit.domain.call.live

/** How this phone hears the one who speaks. */
enum class LiveCallSound {
    Good,
    /** Parts of it are missing. */
    Weak,
    /** Nothing has come for some seconds. */
    Lost,
    /** So many phones away that the sound does not come here, or it is of a newer version of the app. */
    OutOfReach,
    /** The user does not want to hear this person. */
    Muted,
}
