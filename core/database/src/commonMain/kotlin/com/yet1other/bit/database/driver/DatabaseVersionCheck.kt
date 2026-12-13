package com.yet1other.bit.database.driver

import com.yet1other.bit.database.AppDatabase

/**
 * Whether this build may open the database file at all, decided before the app graph, the identity or the mesh
 * service touches it. A build older than the file would crash in the driver ("Can't downgrade database"), so the app
 * shows one screen instead and starts nothing else. Read with [androidDatabaseVersionCheck] or
 * [nativeDatabaseVersionCheck]; both only read `PRAGMA user_version` from a read-only connection.
 */
sealed interface DatabaseVersionCheck {
    /**
     * No file yet (first launch), the same schema, an older one (the driver migrates it, as before), or a file that
     * could not be read: the driver then decides, exactly as it did before this check existed.
     */
    data object CanOpen : DatabaseVersionCheck

    /** Saved by a newer build. Nothing may open the file: not migrated, not renamed, not deleted. */
    data class NewerThanApp(val stored: Long, val supported: Long) : DatabaseVersionCheck
}

/** What the file says about its schema, read without the platform helper's upgrade or downgrade step. */
internal sealed interface StoredVersion {
    /** Nothing at the path: a first launch. The check does not create the file. */
    data object Missing : StoredVersion

    data class Found(val version: Long) : StoredVersion

    /** The file exists but is not a database SQLite can read. Never called "newer". */
    data object Unreadable : StoredVersion
}

internal fun StoredVersion.check(supported: Long = AppDatabase.Schema.version): DatabaseVersionCheck =
    if (this is StoredVersion.Found && version > supported) {
        DatabaseVersionCheck.NewerThanApp(stored = version, supported = supported)
    } else {
        DatabaseVersionCheck.CanOpen
    }
