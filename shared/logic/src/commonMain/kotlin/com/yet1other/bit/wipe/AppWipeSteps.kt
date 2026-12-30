package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore
import com.yet1other.bit.vault.ErasableSecretStore
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the emergency wipe erases in this app (architecture §6.6). The order is [WipeSteps]'s; every step can run again
 * after a crash, and does all it can when a part of it or an earlier step failed. Runs on the main thread (a hold) or
 * inside the launch's blocking resume, so file work moves to a background thread and nothing here waits for the main
 * thread.
 */
internal class AppWipeSteps(
    private val secrets: ErasableSecretStore,
    private val databaseKeys: DatabaseKeyStore,
    /** The launch opens the database through the same ones. */
    private val keyCalls: StoreCalls,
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

    private val secretCalls = StoreCalls()

    /** To the store of [keep]. Three stores and three queues: one that hangs holds up neither of the others. */
    private val keepCalls = StoreCalls()

    /**
     * ADR-052, wipe rule 2: whatever an earlier wipe kept goes, also when this one can copy nothing. Later nobody could
     * tell it from the copy of this wipe, which must stay when the wipe is done again. When it cannot be cleared, the
     * marker says so until one of the next steps could, in whatever process that is.
     */
    override suspend fun begin(): Boolean =
        try {
            clearCopy(FIRST_CLEAR_MILLIS)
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
    override suspend fun stopRuntime() =
        allOf(
            { radio.fence() },
            { database.seal() },
            { mesh?.end() },
            { audio.stop() },
            { platform.stopService() },
            { keepSaved(withContext(Dispatchers.IO) { keyToCopy() }) },
        )

    private suspend fun keepSaved(key: DatabaseKey?) {
        if (key == null) {
            if (earlierLeft) clearEarlier(STORE_MILLIS)
            return
        }
        keepCalls.inTurn(COPY_MILLIS) {
            keep.clear()
            forgetEarlier()
            keep.copy {
                database.awaitIdle()
                platform.savedToKeep(key)?.map { SavedItem(it.text, it.from) }
            }
        } ?: notAnswered()
    }

    /** Not known counts as true: a marker that was cut off is from before anything was erased. */
    private val earlierLeft: Boolean
        get() = marker.earlierLeft() != false

    /** Before a new copy is made, which would go at the next try if the marker still said it is an old one. */
    private fun forgetEarlier() {
        if (earlierLeft) marker.write(earlierLeft = false)
    }

    private suspend fun clearEarlier(limit: Long) {
        clearCopy(limit)
        forgetEarlier()
    }

    private suspend fun clearCopy(limit: Long) {
        keepCalls.inTurn(limit) { keep.clear() } ?: notAnswered()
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
        val state = keyState()
        if (state !is DatabaseKeyState.Present) return null
        return DatabaseKey(state.key).takeIf { platform.databaseFile.version(it) != StoredVersion.Unreadable }
    }

    /** Null when the store refuses, or does not answer, for all of [KEY_WAIT_MILLIS]. */
    private suspend fun keyState(): DatabaseKeyState? =
        keyCalls.reading(KEY_WAIT_MILLIS) {
            var state = databaseKeys.read()
            val asked = TimeSource.Monotonic.markNow()
            while (state == DatabaseKeyState.Unavailable && asked.elapsedNow().inWholeMilliseconds < KEY_WAIT_MILLIS) {
                delay(KEY_POLL_MILLIS)
                state = databaseKeys.read()
            }
            state
        }

    /**
     * The key of the database first, whose loss already makes everything in it unreadable (ADR-006 §5). Then the
     * identity and the keys of every group (ADR-061), after the seal and the end of the mesh: nothing makes a new one.
     * Each store goes as a whole, with its platform key, and has its own time, so one that never answers saves neither
     * the other nor the files. The store of [keep] stays: step 1 has cleared it, or filled it for a user who keeps
     * Saved messages (ADR-052).
     */
    override suspend fun eraseKeys() =
        allOf(
            { if (!keyCalls.erase(STORE_MILLIS) { databaseKeys.erase() }) notAnswered() },
            { if (!secretCalls.erase(STORE_MILLIS) { secrets.erase() }) notAnswered() },
        )

    /**
     * The files of the chats before the database that knows them (ADR-049 §4). One that cannot be deleted fails the
     * step, but the database, which has the keys of the files, goes all the same: what is left cannot be read. A
     * statement that had passed the gate before the seal finishes on the old files first; one that does not end fails
     * the step, but the files go under it.
     */
    override suspend fun eraseDatabase() =
        allOf(
            { files.wipe() },
            {
                withContext(Dispatchers.IO) {
                    val idle = withTimeoutOrNull(IDLE_MILLIS) { database.awaitIdle() }
                    platform.deleteDatabase()
                    check(idle != null) { "a statement still runs" }
                }
            },
        )

    /** An older copy that was not cleared because the disk is full may go now that the database is gone. */
    override suspend fun eraseFiles() =
        allOf(
            { withContext(Dispatchers.IO) { platform.deleteFiles() } },
            { if (earlierLeft) clearEarlier(STORE_MILLIS) },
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

        /**
         * For one store to erase what it has. It clears its file and its platform key up to five times, 100 ms apart,
         * when KSafe makes a key meanwhile, so this leaves almost a second for each of them.
         */
        const val STORE_MILLIS = 5_000L

        /**
         * The marker waits for this one, and nothing is lost when it is too short: step 1 erases once more. A hold
         * comes long after the store was opened, so once is enough here.
         */
        private const val FIRST_CLEAR_MILLIS = 1_500L

        /** To erase the old copy, to make the new one ([SavedKeep.KEEP_MILLIS]), and to erase that when it failed. */
        private const val COPY_MILLIS = SavedKeep.KEEP_MILLIS + STORE_MILLIS
        private const val IDLE_MILLIS = 3_000L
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
