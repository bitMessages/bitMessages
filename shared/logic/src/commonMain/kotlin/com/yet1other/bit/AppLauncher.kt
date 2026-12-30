package com.yet1other.bit

import com.yet1other.bit.common.Log
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.database.health.readTwice
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.wipe.wipeComponentFactory
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The launch on every platform (architecture §7.5), started by the constructor: an unfinished wipe first, then the
 * database ([open]), then the graph, which [createGraph] makes only when the database can be opened. A resumed wipe
 * fences the radio and seals the database like any wipe, so after one that finished the graph gets fresh ones; after
 * one that failed they stay off.
 *
 * It runs on the main thread like everything here, but never holds it up: the stores of the keys and the files are
 * asked on threads of their own, and [start] is [AppStart.Opening] until there is an answer. Whoever needs one waits in
 * [answered] or [askAgain], with a time limit of its own where the system sets one.
 *
 * One opening runs at a time, in the order of [opening]: the launch, a try, or the next app after a wipe. A wipe goes
 * before all of them: a try that finds one drops what it opened, and a hold can only begin once there is a screen, so
 * never during the launch. Damage is found only while an app runs, so never beside an opening that could still use the
 * file.
 *
 * One per process. A database that could not be opened can be asked for again, by the user or by whatever needs the app
 * next ([askAgain]): until it opens there is no graph, so nothing was made that would have to be undone.
 *
 * A database that is found damaged while the app runs closes the app again ([closeDamaged]). The file, its log and its
 * key stay. Main thread only.
 */
class AppLauncher
internal constructor(
    private val wipe: DefaultWipeService,
    private val radios: RadioSwitch,
    private val databases: DatabaseSwitch,
    /** The key of the database is asked for through these, as in the wipe. */
    private val keyCalls: StoreCalls,
    /** On the main thread, for the life of the process. */
    private val scope: CoroutineScope,
    private val open: suspend () -> DatabaseOpening,
    private val databaseExists: () -> Boolean,
    /** Reads the whole file, with the key that opens it. */
    private val check: (DatabaseKey) -> DatabaseCheck,
    /**
     * Ends what runs beside the radio and the database of the graph: the mesh, the voice, the Android service. It waits
     * for nothing.
     */
    private val stopApp: () -> Unit,
    /**
     * Android makes one graph per process: over a damaged database that is whole again the app starts anew. Null: a new
     * graph in this process.
     */
    private val restart: (() -> Unit)? = null,
    private val createGraph: (DatabaseKey) -> AppGraph,
) {
    /** What the system saved of the screens is from before a wipe. */
    private var wiped = false
    private var opened: (AppStart.Ready) -> Unit = {}
    private var ended: () -> Unit = {}
    private var watching: Job? = null
    private val opening = Mutex()
    private val mutableStart = MutableStateFlow<AppStart>(AppStart.Opening())

    val start: StateFlow<AppStart> = mutableStart.asStateFlow()

    init {
        // At once up to the first store that is asked: whatever starts the process goes on beside it.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { opening.withLock { launch() } }
    }

    private suspend fun launch() {
        val showing = scope.launch { showWipe() }
        wiped =
            try {
                wipe.resumeIfMarked()
            } finally {
                showing.cancel()
            }
        if (wipe.state.value is WipeState.Failed) return put(AppStart.WipeUnfinished(wipeComponentFactory(wipe)))
        if (wiped) freshSwitches()
        put(answer(open(OPEN_MILLIS)))
    }

    /**
     * A resumed wipe is over before anybody would read a screen, unless a store hangs: then it can take 20 s, and a
     * splash says nothing.
     */
    private suspend fun showWipe() {
        delay(SPLASH_MILLIS)
        // Not before: C11 would ask for a hold.
        wipe.state.first { it is WipeState.Erasing }
        mutableStart.value = AppStart.Opening(LaunchComponent.Start.WipeUnfinished(wipeComponentFactory(wipe)))
    }

    /** The answer of the launch, or of the next app after a wipe. */
    suspend fun answered(): AppStart.Answer = start.filterIsInstance<AppStart.Answer>().first()

    /**
     * [action] gets each app that is opened, the one that is there already too: here the platform starts what works
     * over a graph. [closed] ends it, when the app is closed over a damaged database. A wipe does not come here: it
     * ends the process, or the next app follows.
     */
    fun onOpened(closed: () -> Unit = {}, action: (AppStart.Ready) -> Unit) {
        opened = action
        ended = closed
        (start.value as? AppStart.Ready)?.let(action)
    }

    /**
     * For whatever needs the app now: a screen that is made, a start by the system, the first unlock. During the launch
     * it gets that answer, and during a try of somebody else that one. It asks itself only when the phone did not give
     * the data before, and not while the key store still owes an older answer: the screen waits for that.
     */
    suspend fun askAgain(): AppStart.Answer {
        if ((start.value as? AppStart.DatabaseClosed)?.opensLater == true) {
            when {
                opening.isLocked -> withTimeoutOrNull(OPEN_MILLIS) { opening.withLock {} }
                !keyCalls.hangs -> openOnceMore(OPEN_MILLIS)
            }
        }
        return answered()
    }

    /** The whole opening once more, one at a time. */
    suspend fun tryAgain(): AppStart.Answer {
        openOnceMore(TRY_MILLIS)
        // A wipe that ended meanwhile opens the next app after this.
        return answered()
    }

    private suspend fun openOnceMore(limit: Long) = opening.withLock {
        val before = start.value
        if (before is AppStart.DatabaseClosed && wipe.state.value == WipeState.Idle) {
            val found = open(limit)
            // An erase that began meanwhile goes first. One that is over already has opened the next app
            // ([openAfterWipe]), and what was found
            // here is from before it.
            // The damage may be in any page, and the opening reads only the first: so the whole file, before anything
            // uses it.
            val wasDamaged = before.launch.why == Why.Damaged
            val opens = !wasDamaged || (found is DatabaseOpening.Ready && isNotDamaged(found.key))
            if (opens && wipe.state.value == WipeState.Idle && start.value === before) {
                if (wasDamaged) reopen(found) else put(answer(found))
            }
        }
    }

    /**
     * A check that could not read to the end says nothing against the file: the app opens, and the first error asks
     * again. False when a hold or a wipe came first: it ends the check.
     */
    private suspend fun isNotDamaged(key: DatabaseKey): Boolean = coroutineScope {
        val reading = async { check(key).readTwice() }
        val wiping = launch {
            wipe.state.first { it != WipeState.Idle }
            reading.cancel()
        }
        try {
            reading.await() != FileCondition.Damaged
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        } finally {
            wiping.cancel()
        }
    }

    private fun reopen(found: DatabaseOpening) {
        if (restart != null) return restart()
        freshSwitches()
        put(answer(found))
    }

    /**
     * The database under [app] is damaged for good. The app is cut off as in a wipe: the radio first, so nothing more
     * is acked that could not be stored; then the database, since a write over a wrong page can spread the damage. The
     * file, its log and its key stay as they are: no checkpoint, no repair.
     *
     * A wipe that is on its way goes first, also a hold that may still end: C11 must not go away under the finger. So
     * this does not wait for [opening], where a hold could begin: while [app] is the start, nothing opens.
     */
    private suspend fun closeDamaged(app: AppStart.Ready) {
        radios.fence()
        databases.seal()
        stopApp()
        if (withTimeoutOrNull(IDLE_MILLIS) { databases.awaitIdle() } == null)
            Log.w(TAG, "a statement still runs over the damaged database")
        wipe.state.first { it == WipeState.Idle }
        if (start.value !== app) return
        put(closed("damaged", Why.Damaged))
        ended()
    }

    private fun watch(app: AppStart.Ready) {
        watching?.cancel()
        watching = scope.launch {
            databases.awaitDamage()
            closeDamaged(app)
        }
    }

    /** After a wipe in a process that goes on (Apple): over a new radio generation and a new database gate. */
    internal suspend fun openAfterWipe() {
        wiped = true
        // Nobody gets the app that was wiped any more.
        put(AppStart.Opening())
        opening.withLock {
            freshSwitches()
            put(answer(open(OPEN_MILLIS)))
        }
    }

    /**
     * A key store that does not answer in time is one that gives nothing now. Its late answer makes no graph: nobody
     * gets it. A key that it still makes then is found by the next try, which starts after it, and an erase outlives it
     * ([StoreCalls]).
     */
    private suspend fun open(limit: Long): DatabaseOpening =
        keyCalls.inTurn(limit) { open() } ?: DatabaseOpening.TryAgain

    private fun freshSwitches() {
        radios.next()
        databases.next()
    }

    private fun put(start: AppStart) {
        mutableStart.value = start
        if (start is AppStart.Ready) opened(start)
    }

    private fun answer(found: DatabaseOpening): AppStart.Answer =
        when (found) {
            is DatabaseOpening.Ready -> AppStart.Ready(createGraph(found.key), restoresState = !wiped).also(::watch)
            is DatabaseOpening.Newer ->
                AppStart.DatabaseNewer(LaunchComponent.Start.DatabaseNewer(wipeComponentFactory(wipe)))
            DatabaseOpening.TryAgain -> closed("not given now", if (databaseExists()) Why.NotNow else Why.NotReady)
            is DatabaseOpening.Unreadable ->
                closed(
                    found.reason.name,
                    when (found.reason) {
                        Reason.PLAINTEXT -> Why.OlderVersion
                        Reason.DAMAGED_KEY -> Why.DamagedKey
                        Reason.NO_KEY,
                        Reason.WRONG_KEY_OR_DAMAGED_FILE -> Why.Unreadable
                    },
                )
        }

    private fun closed(reason: String, why: Why): AppStart.Answer {
        Log.w(TAG, "the database is not opened: $reason")
        return AppStart.DatabaseClosed(
            LaunchComponent.Start.DatabaseClosed(
                why = why,
                erase = wipeComponentFactory(wipe),
                tryAgain = { tryAgain().launch },
            ),
        )
    }

    private companion object {
        const val TAG = "Launch"

        /**
         * While the splash is on screen, or a start by the system waits. A damaged key takes three reads in two
         * seconds.
         */
        const val OPEN_MILLIS = 4_000L

        /** How long a resumed wipe runs behind the splash. */
        const val SPLASH_MILLIS = 1_000L

        /** While a screen says that it tries. For a key store that is only slow. */
        const val TRY_MILLIS = 10_000L

        /** As in the wipe, for a statement that was running. The screen does not wait longer for it. */
        const val IDLE_MILLIS = 3_000L
    }
}
