package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.eraseKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the emergency wipe erases in this app (architecture §6.6). The order is [WipeSteps]'s; every step can run again
 * after a crash, and does all it can when a part of it or an earlier step failed. Runs on the main thread (a hold) or
 * inside the launch's blocking resume, so file work moves to a background thread and nothing here waits for the main
 * thread.
 */
internal class AppWipeSteps(
    private val secrets: SecretStore,
    private val databaseKeys: DatabaseKeyStore,
    private val radio: RadioSwitch,
    private val database: DatabaseSwitch,
    private val keep: SavedKeep,
    private val marker: WipeMarker,
    private val platform: PlatformWipe,
    private val audio: AudioSwitch,
    private val files: FileSwitch,
    /** iOS: the process goes on after the wipe, so the old mesh ends by itself. On Android it ends with the process. */
    private val mesh: MeshSwitch? = null,
) : WipeSteps {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val keyRead = LimitedCalls(scope)
    private val keyErase = LimitedCalls(scope)
    private val identityErase = LimitedCalls(scope)
    private val savedCopy = LimitedCalls(scope)

    /**
     * ADR-052, wipe rule 2: whatever an earlier wipe kept goes, also when this one can copy nothing. Later nobody could
     * tell it from the copy of this wipe, which must stay when the wipe is done again. When it cannot be cleared, the
     * marker says so until one of the next steps could, in whatever process that is.
     */
    override suspend fun begin(): Boolean = try {
        clearEntry(SavedKeep.KEEP_MILLIS)
        false
    } catch (_: Throwable) {
        currentCoroutineContext().ensureActive()
        true
    }

    /**
     * First the app is cut off: the radio, then the database, so the graph that is wiped can no longer start a
     * statement or open a connection and make a new `app.db` after the old one is gone. The mesh ends, and the voice
     * note that plays or records stops, on every way into the erase (ADR-052 amendment 1, rule 8): after the fence and
     * the seal, so a recording that the stop ends can neither be sent nor stored.
     *
     * Then ADR-052, wipe rules 2 to 4: what is in the way of a new copy goes, and Saved messages are copied, if the
     * user chose to keep them, from the database file itself: the same for a hold and for a resume at launch, which has
     * no graph. When nothing can be copied, the copy that this wipe made before is left as it is ([keyToCopy]).
     */
    override suspend fun stopRuntime() = allOf(
        { radio.fence() },
        { database.seal() },
        { mesh?.end() },
        { audio.stop() },
        { platform.stopService() },
        { keepSaved(withContext(Dispatchers.Default) { keyToCopy() }) },
    )

    private suspend fun keepSaved(key: DatabaseKey?) {
        if (key == null) {
            if (earlierLeft) clearEarlier(STORE_MILLIS)
            return
        }
        savedCopy.within(STORE_MILLIS) {
            keep.clear()
            forgetEarlier()
            keep.copy {
                database.awaitIdle()
                platform.savedToKeep(key)?.map { SavedItem(it.text, it.from) }
            }
        } ?: notAnswered()
    }

    /** Not known counts as true: a marker that was cut off is from before anything was erased. */
    private val earlierLeft: Boolean get() = marker.earlierLeft() != false

    /** Before a new copy is made, which would go at the next try if the marker still said it is an old one. */
    private fun forgetEarlier() {
        if (earlierLeft) marker.write(earlierLeft = false)
    }

    private suspend fun clearEarlier(limit: Long) {
        clearEntry(limit)
        forgetEarlier()
    }

    private suspend fun clearEntry(limit: Long) {
        savedCopy.within(limit) { keep.clear() } ?: notAnswered()
    }

    /**
     * The key to copy Saved messages with, null when there is nothing to copy (ADR-006 §5). Then the copy that is there
     * stays, since it is this wipe's ([begin]):
     * - no `app.db`, or no key beside it: an earlier try erased it, after it had made the copy;
     * - a damaged key, or a file that nobody can read: there is nothing to put in its place;
     * - a key store that refuses for all of [KEY_WAIT_MILLIS] or does not answer: the notes are lost, since the wipe is
     *   worth more than they are.
     *
     * The file is asked through SQLite only, never opened by hand ([DatabaseFile.header]): the app still has it open,
     * and closing it would drop the locks of SQLite.
     */
    private suspend fun keyToCopy(): DatabaseKey? {
        if (!platform.databaseExists()) return null
        val state = keyRead.within(KEY_WAIT_MILLIS) {
            var state = databaseKeys.read()
            while (state == DatabaseKeyState.Unavailable) {
                delay(KEY_POLL_MILLIS)
                state = databaseKeys.read()
            }
            state
        }
        if (state !is DatabaseKeyState.Present) return null
        return DatabaseKey(state.key).takeIf { platform.databaseFile.version(it) != StoredVersion.Unreadable }
    }

    /**
     * The key of the database first, whose loss already makes everything in it unreadable (ADR-006 §5). Then the
     * identity and the keys of every group (ADR-061), after the seal and the end of the mesh: nothing makes a new one.
     * Each has its own time, so one store that never answers saves neither the other nor the files. What else is in the
     * store of the identity stays: [SavedKeep.ENTRY], which step 1 has cleared, or filled for a user who keeps Saved
     * messages (ADR-052).
     */
    override suspend fun eraseKeys() = allOf(
        { keyErase.within(STORE_MILLIS) { databaseKeys.erase() } ?: notAnswered() },
        { identityErase.within(STORE_MILLIS) { secrets.eraseKeys() } ?: notAnswered() },
    )

    /**
     * The files of the chats before the database that knows them (ADR-049 §4). One that cannot be deleted fails the
     * step, but the database, which has the keys of the files, goes all the same: what is left cannot be read. A
     * statement that had passed the gate before the seal finishes on the old files first; one that does not end fails
     * the step, but the files go under it.
     */
    override suspend fun eraseDatabase() = allOf(
        { files.wipe() },
        {
            withContext(Dispatchers.Default) {
                val idle = withTimeoutOrNull(IDLE_MILLIS) { database.awaitIdle() }
                platform.deleteDatabase()
                check(idle != null) { "a statement still runs" }
            }
        },
    )

    /** An older copy that was not cleared because the disk is full may go now that the database is gone. */
    override suspend fun eraseFiles() = allOf(
        { withContext(Dispatchers.Default) { platform.deleteFiles() } },
        { if (earlierLeft) clearEarlier(SavedKeep.KEEP_MILLIS) },
    )

    override suspend fun clearSystemTraces() = platform.clearSystemTraces()

    /** Each of [parts], also after one that failed; then the first failure is thrown. */
    private suspend fun allOf(vararg parts: suspend () -> Unit) {
        var refused: Throwable? = null
        for (part in parts) {
            try {
                part()
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                refused = refused ?: e
            }
        }
        refused?.let { throw it }
    }

    private fun notAnswered(): Nothing = error("a store did not answer in time")

    internal companion object {
        /** A Keystore or Keychain that is only busy answers long before that, and nobody waits longer for a wipe. */
        const val KEY_WAIT_MILLIS = 3_000L
        private const val KEY_POLL_MILLIS = 200L

        /** For one store to erase or to write what it has to. */
        const val STORE_MILLIS = 5_000L
        private const val IDLE_MILLIS = 3_000L
    }
}

/**
 * Calls to a store that may answer late or never. [within] leaves one that is too slow behind; it cannot be taken back,
 * and may land at any time. So the calls run one after another: a try that got its answer knows that nothing older is
 * on its way, which could erase the keys of the next identity.
 */
private class LimitedCalls(private val scope: CoroutineScope) {
    private val turn = Mutex()

    /** Null when there is no answer in [millis]. */
    suspend fun <T : Any> within(millis: Long, call: suspend () -> T): T? {
        val answer = scope.async { turn.withLock { call() } }
        return withContext(Dispatchers.Default) { withTimeoutOrNull(millis) { answer.await() } }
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
