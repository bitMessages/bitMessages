package com.yet1other.bit.wipe

import com.yet1other.bit.vault.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the emergency wipe erases in this app (architecture §6.6). The order is [WipeSteps]'s; every step can run
 * again after a crash. Runs on the main thread (a hold) or inside the launch's blocking resume, so file work moves to
 * a background thread and nothing here waits for the main thread.
 */
internal class AppWipeSteps(
    private val secrets: SecretStore,
    private val radio: RadioSwitch,
    private val database: DatabaseSwitch,
    private val keep: SavedKeep,
    private val platform: PlatformWipe,
) : WipeSteps {

    override suspend fun stopRuntime() {
        radio.fence()
        // ADR-052: first whatever an earlier wipe kept goes, and the step fails if it does not; then, while the
        // database is still open, Saved messages are copied if the user chose to keep them.
        keep.clear()
        keep.copy()
        // Before the files go: the graph that is wiped can no longer start a statement or open a connection.
        database.seal()
        platform.stopService()
    }

    /**
     * Interim until `KeyVault.wipeAll()` (ADR-005: clearAll on the stores): the identity entry is overwritten with
     * nothing, which `DefaultKeyVault` reads as Absent. The store's only other entry is [SavedKeep.ENTRY], which step 1 has
     * already cleared, or filled for a user who keeps Saved messages (ADR-052).
     */
    override suspend fun eraseKeys() = secrets.put(IDENTITY_ENTRY, "")

    override suspend fun eraseDatabase() {
        // A statement that had passed the gate before the seal finishes on the old files first.
        database.awaitIdle()
        withContext(Dispatchers.Default) { platform.deleteDatabase() }
    }

    override suspend fun eraseFiles() = withContext(Dispatchers.Default) { platform.deleteFiles() }

    override suspend fun clearSystemTraces() = platform.clearSystemTraces()

    companion object {
        /** `DefaultKeyVault`'s entry (private there); `WipeStepsTest` fails if the two drift apart. */
        internal const val IDENTITY_ENTRY = "identity.keys.v2"
    }
}

/** The platform's part of the wipe. Each throws when it could not finish; erasing what is gone succeeds. */
internal interface PlatformWipe {
    /** Android: the mesh foreground service. Apple: nothing. */
    fun stopService()

    /** `app.db` and its side files. */
    fun deleteDatabase()

    /** Media, partial transfers, avatars and caches. */
    fun deleteFiles()

    /** Notifications; Android: dynamic shortcuts. */
    fun clearSystemTraces()
}
