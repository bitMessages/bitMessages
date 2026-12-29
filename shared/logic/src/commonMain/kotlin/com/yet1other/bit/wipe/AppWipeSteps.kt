package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseHeader
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.eraseKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the emergency wipe erases in this app (architecture §6.6). The order is [WipeSteps]'s; every step can run
 * again after a crash. Runs on the main thread (a hold) or inside the launch's blocking resume, so file work moves to
 * a background thread and nothing here waits for the main thread.
 */
internal class AppWipeSteps(
    private val secrets: SecretStore,
    private val databaseKeys: DatabaseKeyStore,
    private val radio: RadioSwitch,
    private val database: DatabaseSwitch,
    private val keep: SavedKeep,
    private val platform: PlatformWipe,
    private val audio: AudioSwitch,
    private val files: FileSwitch,
    /** iOS: the process goes on after the wipe, so the old mesh ends by itself. On Android it ends with the process. */
    private val mesh: MeshSwitch? = null,
) : WipeSteps {

    /** Null when the store gives no answer in time. */
    private suspend fun keyState(): DatabaseKeyState? = withTimeoutOrNull(KEY_WAIT_MILLIS) {
        var state = databaseKeys.read()
        while (state == DatabaseKeyState.Unavailable) {
            delay(KEY_POLL_MILLIS)
            state = databaseKeys.read()
        }
        state
    }

    /** [begin] could not clear what an earlier wipe kept. */
    private var oldCopyLeft = false

    /**
     * ADR-052, wipe rule 2: whatever an earlier wipe kept goes, also when this one can copy nothing. Later nobody could tell it from the copy of this
     * wipe, which must stay when the wipe is done again. When it cannot be cleared, the next step has to.
     */
    override suspend fun begin() {
        oldCopyLeft = try {
            withTimeoutOrNull(SavedKeep.KEEP_MILLIS) { keep.clear() } == null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
    }

    /**
     * ADR-052, wipe rules 2 to 4. What is in the way of a new copy goes first, and the step fails if it does not. Then
     * Saved messages are copied, if the user chose to keep them, from the database file itself: the same for a hold and
     * for a resume at launch, which has no graph. When nothing can be copied, the copy that this wipe made before is left as it is ([keyToCopy]). A voice note that plays or records stops here too ([AudioSwitch]), on every
     * way into the erase.
     */
    override suspend fun stopRuntime() {
        radio.fence()
        val key = withContext(Dispatchers.Default) { keyToCopy() }
        if (key != null || oldCopyLeft) keep.clear()
        oldCopyLeft = false
        // Before the files go: the graph that is wiped can no longer start a statement or open a connection.
        database.seal()
        mesh?.end()
        // ADR-052 amendment 1, rule 8: the note that plays and the one being recorded end here, before any file goes.
        // After the radio fence and the seal, so a recording that the stop ends can neither be sent nor stored.
        audio.stop()
        if (key != null) {
            keep.copy {
                database.awaitIdle()
                platform.savedToKeep(key)?.map { SavedItem(it.text, it.from) }
            }
        }
        platform.stopService()
    }

    /**
     * The key to copy Saved messages with, null when there is nothing to copy (ADR-006 §5). Then the copy that is there stays, since it is this wipe's ([begin]):
     * - no `app.db`, or no key beside it: this wipe was interrupted after it had made the copy;
     * - a damaged key, or a file that nobody can read: there is nothing to put in its place.
     *
     * A key store that refuses for now says none of this. It is asked again for [KEY_WAIT_MILLIS]; then the step fails and is done again.
     */
    private suspend fun keyToCopy(): DatabaseKey? {
        if (!platform.databaseExists()) return null
        val file = platform.databaseFile
        return when (file.header()) {
            DatabaseHeader.MISSING, DatabaseHeader.PLAINTEXT -> null
            // Refused: the copy fails as well, and the wipe keeps nothing.
            DatabaseHeader.ENCRYPTED, DatabaseHeader.REFUSED -> when (val state = keyState()) {
                DatabaseKeyState.Absent, DatabaseKeyState.Damaged -> null
                null, DatabaseKeyState.Unavailable -> error("the key of the database is not given now")
                is DatabaseKeyState.Present -> DatabaseKey(state.key).takeIf { file.version(it) != StoredVersion.Unreadable }
            }
        }
    }

    /**
     * The key of the database first, whose loss already makes everything in it unreadable (ADR-006 §5). Then the identity and the keys of every group (ADR-061), after the seal and the end of the mesh: nothing makes a new one. What else is in the store
     * stays: [SavedKeep.ENTRY], which step 1 has already cleared, or filled for a user who keeps Saved messages (ADR-052).
     */
    override suspend fun eraseKeys() = eraseKeys(databaseKeys, secrets)

    /**
     * The files of the chats before the database that knows them (ADR-049 §4). One that cannot be deleted fails the step, but the database, which
     * has the keys of the files, goes all the same: what is left cannot be read.
     */
    override suspend fun eraseDatabase() {
        try {
            files.wipe()
        } finally {
            // A statement that had passed the gate before the seal finishes on the old files first.
            database.awaitIdle()
            withContext(Dispatchers.Default) { platform.deleteDatabase() }
        }
    }

    override suspend fun eraseFiles() = withContext(Dispatchers.Default) { platform.deleteFiles() }

    override suspend fun clearSystemTraces() = platform.clearSystemTraces()

    internal companion object {
        /** A Keystore or Keychain that is only busy answers long before that, and nobody waits longer for a wipe. */
        const val KEY_WAIT_MILLIS = 3_000L
        private const val KEY_POLL_MILLIS = 200L
    }
}

/** The platform's part of the wipe. Each throws when it could not finish; erasing what is gone succeeds. */
internal interface PlatformWipe {
    /** Android: the mesh foreground service. Apple: nothing. */
    fun stopService()

    /** `app.db` is there: a wipe has not reached the database step yet. */
    fun databaseExists(): Boolean

    /** The same file, for what it says of itself. */
    val databaseFile: DatabaseFile

    /**
     * The Saved messages to keep, read from `app.db` over a short-lived connection of its own; null when the user did not
     * choose to keep them. Blocking; throws when the file cannot be read, and the wipe then keeps nothing.
     */
    suspend fun savedToKeep(key: DatabaseKey): List<SavedToKeep>?

    /** `app.db`, then its side files ([databaseExists] decides what a resumed wipe repeats). */
    fun deleteDatabase()

    /** Media, partial transfers, avatars and caches. */
    fun deleteFiles()

    /** Notifications; Android: dynamic shortcuts. */
    suspend fun clearSystemTraces()
}
