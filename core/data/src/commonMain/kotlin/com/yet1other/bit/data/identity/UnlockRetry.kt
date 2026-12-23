package com.yet1other.bit.data.identity

/** What waits for the phone's keys: iOS may refuse them while it is locked. */
fun interface UnlockRetry {
    /**
     * The phone was unlocked. Reads the identity again if the keys were refused, and starts the mesh if it should run and
     * could not. Changes nothing otherwise.
     */
    fun unlocked()
}
