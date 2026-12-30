package com.yet1other.bit.domain.wipe

/** The steps of architecture §6.6 after the marker, in their order. */
enum class WipeStep {
    /** Writing the marker (step 0). */
    Marker,

    /** Advertising, scanning, links and the Android foreground service (step 1). */
    StopRuntime,

    /** The identity keys and every other secret (step 2): first, so nothing can be signed or read after it. */
    Keys,

    /** `app.db` with `-wal`, `-shm` and `-journal` (step 3). */
    Database,

    /** Media, partial transfers, avatars and caches (step 4). */
    Files,

    /** Notifications and Android dynamic shortcuts (step 5). */
    SystemTraces,

    /** Removing the marker (step 6). */
    Finish,
}
