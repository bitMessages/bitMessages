package com.yet1other.bit.audio

/**
 * The platform's lock: a wipe cannot suspend here, and the common library has no lock that waits without suspending.
 */
internal interface DraftLock {
    fun <T> hold(block: () -> T): T
}
