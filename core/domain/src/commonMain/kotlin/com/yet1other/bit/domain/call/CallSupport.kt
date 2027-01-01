package com.yet1other.bit.domain.call

/** Whether this phone can make calls. */
enum class CallSupport {
    /** Switched off in this build: nothing of calls is shown. */
    Off,

    /** Its encoder was not tried yet, which the first start of the mesh does. */
    Unknown,

    /** Its encoder does not make the frames a call needs. */
    No,
    Yes,
}
