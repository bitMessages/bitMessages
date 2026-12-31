package com.yet1other.bit.wipe

/**
 * The wipe marker of §6.6, step 0: written and synced to disk before anything is erased, removed only after the last
 * step. While it exists, the app resumes the wipe at launch before it opens the vault or the database.
 */
interface WipeMarker {
    fun exists(): Boolean

    /**
     * Creates the marker, or changes it in place, and syncs it to disk. Throws if it could not. [earlierLeft]:
     * something of an earlier wipe is still there, which must not be taken for what this wipe keeps.
     */
    fun write(earlierLeft: Boolean = false)

    /** What [write] was told last, also in an earlier process. Null without a marker that was written whole. */
    fun earlierLeft(): Boolean?

    /** Removes it; a missing marker is not an error. Throws if it could not. */
    fun delete()
}
