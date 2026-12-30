package com.yet1other.bit

import com.yet1other.bit.common.Log
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.wipe.wipeComponentFactory
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The launch on every platform (architecture §7.5), run by the constructor: an unfinished wipe first, then the database ([open]), then the graph,
 * which [createGraph] makes only when the database can be opened. A resumed wipe fences the radio and seals the database like any wipe, so after one
 * that finished the graph gets fresh ones; after one that failed they stay off.
 *
 * One per process. A database that could not be opened can be asked for again, by the user or by whatever needs the app next ([askAgain]): until it
 * opens there is no graph, so nothing was made that would have to be undone. Main thread only.
 */
class AppLauncher internal constructor(
    private val wipe: DefaultWipeService,
    private val radios: RadioSwitch,
    private val databases: DatabaseSwitch,
    /** The key of the database is asked for through these, as in the wipe. */
    private val keyCalls: StoreCalls,
    private val open: suspend () -> DatabaseOpening,
    private val databaseExists: () -> Boolean,
    private val createGraph: (DatabaseKey) -> AppGraph,
) {
    /** What the system saved of the screens is from before a wipe. */
    private var wiped = false
    private var opened: (AppStart.Ready) -> Unit = {}
    private val opening = Mutex()
    private val mutableStart = MutableStateFlow(launch())

    val start: StateFlow<AppStart> = mutableStart.asStateFlow()

    private fun launch(): AppStart {
        wiped = runBlocking { wipe.resumeIfMarked() }
        if (wipe.state.value is WipeState.Failed) return AppStart.WipeUnfinished(wipeComponentFactory(wipe))
        if (wiped) freshSwitches()
        return answer(runBlocking { open(BLOCKED_MILLIS) })
    }

    /** [action] gets each app that is opened, the one that is there already too: here the platform starts what works over a graph. */
    fun onOpened(action: (AppStart.Ready) -> Unit) {
        opened = action
        (start.value as? AppStart.Ready)?.let(action)
    }

    /**
     * For whatever needs the app now: a screen that is made, a start by the system, the first unlock. It blocks as the launch does, and asks only
     * when the phone did not give the data before. While another try runs it changes nothing, and while the key store still owes an older answer it
     * does not wait for that once more: the screen tries without blocking.
     */
    fun askAgain(): AppStart {
        val closed = start.value as? AppStart.DatabaseClosed
        // A try that runs would need this thread to end.
        if (closed?.opensLater == true && !opening.isLocked && !keyCalls.hangs) runBlocking { tryAgain(BLOCKED_MILLIS) }
        return start.value
    }

    /** The whole opening once more, one at a time. Whoever waited for another try gets its answer. */
    suspend fun tryAgain(): AppStart = tryAgain(TRY_MILLIS)

    private suspend fun tryAgain(limit: Long): AppStart = opening.withLock {
        val before = start.value
        if (before is AppStart.DatabaseClosed && wipe.state.value == WipeState.Idle) {
            val found = open(limit)
            // An erase that began meanwhile goes first. One that is over already has opened the next app ([openAfterWipe]), and what was found
            // here is from before it.
            if (wipe.state.value == WipeState.Idle && start.value === before) put(answer(found))
        }
        start.value
    }

    /** After a wipe in a process that goes on (Apple): over a new radio generation and a new database gate. */
    internal fun openAfterWipe() {
        wiped = true
        freshSwitches()
        put(answer(runBlocking { open(BLOCKED_MILLIS) }))
    }

    /**
     * A key store that does not answer in time is one that gives nothing now. Its late answer makes no graph: nobody gets it. A key that it still
     * makes then is found by the next try, which starts after it, and an erase outlives it ([StoreCalls]).
     */
    private suspend fun open(limit: Long): DatabaseOpening = keyCalls.inTurn(limit) { open() } ?: DatabaseOpening.TryAgain

    private fun freshSwitches() {
        radios.next()
        databases.next()
    }

    private fun put(start: AppStart) {
        mutableStart.value = start
        if (start is AppStart.Ready) opened(start)
    }

    private fun answer(found: DatabaseOpening): AppStart = when (found) {
        is DatabaseOpening.Ready -> AppStart.Ready(createGraph(found.key), restoresState = !wiped)
        is DatabaseOpening.Newer -> AppStart.DatabaseNewer
        DatabaseOpening.TryAgain -> closed("not given now", if (databaseExists()) Why.NotNow else Why.NotReady)
        is DatabaseOpening.Unreadable ->
            closed(
                found.reason.name,
                when (found.reason) {
                    Reason.PLAINTEXT -> Why.OlderVersion
                    Reason.DAMAGED_KEY -> Why.DamagedKey
                    Reason.NO_KEY, Reason.WRONG_KEY_OR_DAMAGED_FILE -> Why.Unreadable
                },
            )
    }

    private fun closed(reason: String, why: Why): AppStart {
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

        /** While the main thread waits. A damaged key takes three reads in two seconds. */
        const val BLOCKED_MILLIS = 4_000L

        /** While a screen says that it tries. For a key store that is only slow. */
        const val TRY_MILLIS = 10_000L
    }
}
