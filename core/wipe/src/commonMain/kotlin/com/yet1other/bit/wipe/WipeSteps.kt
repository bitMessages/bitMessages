package com.yet1other.bit.wipe

/**
 * What each step of architecture §6.6 erases, given by the app. A step that did not finish throws. The steps after it
 * still run, but the marker stays, so the next try (a new hold, or the next launch) runs every step again. Therefore
 * each step:
 * - erases all it can before it throws;
 * - is safe when an earlier one failed, and safe to repeat: erasing what is already gone succeeds;
 * - ends in a limited time, also when a part of the phone never answers, or the steps after it never come.
 */
interface WipeSteps {
    /**
     * A new wipe, right before its marker is written; not called when one is done again. For what only the start can
     * tell: a thing that is there now is from before this wipe. True when it could not be cleared; the marker remembers
     * that ([WipeMarker.earlierLeft]). It never throws and never waits long, since the marker comes after it.
     */
    suspend fun begin(): Boolean = false

    /**
     * Step 1: no new packets and no new writes (advertising, scanning, links, the foreground service). It cuts the app
     * off first of all.
     */
    suspend fun stopRuntime()

    /** Step 2: the identity keys and every other secret. */
    suspend fun eraseKeys()

    /** Step 3: `app.db`, `-wal`, `-shm` and `-journal`. */
    suspend fun eraseDatabase()

    /** Step 4: media, partial transfers, avatars and caches. */
    suspend fun eraseFiles()

    /** Step 5: notifications; on Android, dynamic shortcuts. */
    suspend fun clearSystemTraces()
}

/**
 * The wipe marker of §6.6, step 0: written and synced to disk before anything is erased, removed only after the last
 * step. While it exists, the app resumes the wipe at launch before it opens the vault or the database.
 */
interface WipeMarker {
    fun exists(): Boolean

    /**
     * Creates the marker, or changes it in place, and syncs it to disk. Throws if it could not. [earlierLeft]: something
     * of an earlier wipe is still there, which must not be taken for what this wipe keeps.
     */
    fun write(earlierLeft: Boolean = false)

    /** What [write] was told last, also in an earlier process. Null without a marker that was written whole. */
    fun earlierLeft(): Boolean?

    /** Removes it; a missing marker is not an error. Throws if it could not. */
    fun delete()
}
