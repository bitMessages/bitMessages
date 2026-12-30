package com.yet1other.bit.audio

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/**
 * Every file the voice notes write by themselves (a decoded note, joined parts) goes through [write], so the emergency
 * wipe can end them (ADR-052 amendment 1, rule 8). A decode that runs when the erase starts would otherwise write its
 * WAV after the drafts folder was emptied, and on iOS the process goes on after a wipe, so the file would stay.
 *
 * One per graph. [write] runs on a background thread, [shutDown] on the main thread.
 */
@SingleIn(AppScope::class)
@Inject
class DraftWrites {
    private val lock = draftLock()

    /** Under [lock]. */
    private var shut = false

    /**
     * Runs [block], which writes one file; only that, the lock is held meanwhile. False when it threw, or was not run
     * after [shutDown].
     */
    internal fun write(block: () -> Unit): Boolean = lock.hold { !shut && runCatching(block).isSuccess }

    /** No write starts from now on, and none is running when this returns: it waits for one that is (at most 2 MB). */
    internal fun shutDown() {
        lock.hold { shut = true }
    }
}

/**
 * The platform's lock: a wipe cannot suspend here, and the common library has no lock that waits without suspending.
 */
internal interface DraftLock {
    fun <T> hold(block: () -> T): T
}

internal expect fun draftLock(): DraftLock
