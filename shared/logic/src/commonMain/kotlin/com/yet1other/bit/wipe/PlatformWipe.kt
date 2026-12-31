package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.saved.SavedToKeep

/** The platform's part of the wipe. Each throws when it could not finish; erasing what is gone succeeds. */
internal interface PlatformWipe {
    /** Android: the mesh foreground service. Apple: nothing. */
    fun stopService()

    /** `app.db` is there: a wipe has not reached the database step yet. */
    fun databaseExists(): Boolean

    /** The same file, for what it says of itself. */
    val databaseFile: DatabaseFile

    /**
     * The Saved messages to keep, read from `app.db` over a short-lived connection of its own; null when the user did
     * not choose to keep them. Blocking; throws when the file cannot be read, and the wipe then keeps nothing.
     */
    suspend fun savedToKeep(key: DatabaseKey): List<SavedToKeep>?

    /** `app.db`, then its side files ([databaseExists] decides what a resumed wipe repeats). */
    fun deleteDatabase()

    /** Media, partial transfers, avatars and caches. */
    fun deleteFiles()

    /** Notifications; Android: dynamic shortcuts. */
    suspend fun clearSystemTraces()
}
