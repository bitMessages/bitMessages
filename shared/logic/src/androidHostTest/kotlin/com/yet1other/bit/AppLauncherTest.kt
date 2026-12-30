package com.yet1other.bit

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.WriteResult
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.MemoryMarker
import com.yet1other.bit.wipe.QuietRadio
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import com.yet1other.bit.wipe.WipeSteps
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The launch gate of package A. Everything that can reach the database, the identity, Bluetooth or
 * MeshServiceController hangs off the graph, so a launch without a graph starts none of them.
 */
class AppLauncherTest {

    private val marker = MemoryMarker()
    private var answer: DatabaseOpening = DatabaseOpening.TryAgain
    private var onOpen: suspend () -> Unit = {}
    private var asked = 0
    private var databaseExists = true
    private var graphs = 0
    private var stepRuns: suspend () -> Unit = {}
    private lateinit var service: DefaultWipeService

    private fun ready() = DatabaseOpening.Ready(DatabaseKey(ByteArray(DatabaseKey.SIZE)))

    private lateinit var databases: DatabaseSwitch
    private lateinit var radios: RadioSwitch

    /** What the check of the whole file says. */
    private var read: suspend () -> FileCondition = { fail("nothing is damaged") }
    private var stops = 0
    private var stopped: () -> Unit = {}

    /** The database of the last graph. Each statement of it meets a damaged page. */
    private var damaged: DatabaseDriverFactory? = null

    private fun TestScope.launcher(restart: (() -> Unit)? = null): AppLauncher {
        val steps =
            object : WipeSteps {
                override suspend fun stopRuntime() = stepRuns()

                override suspend fun eraseKeys() = Unit

                override suspend fun eraseDatabase() = Unit

                override suspend fun eraseFiles() = Unit

                override suspend fun clearSystemTraces() = Unit
            }
        service = DefaultWipeService(marker, steps, backgroundScope, MonotonicClock { testScheduler.currentTime }) {}
        radios = RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        databases = DatabaseSwitch(StandardTestDispatcher(testScheduler))
        val check = DatabaseCheck { read() }
        return AppLauncher(
            wipe = service,
            radios = radios,
            databases = databases,
            keyCalls = StoreCalls(),
            scope = backgroundScope,
            open = {
                asked++
                onOpen()
                answer
            },
            databaseExists = { databaseExists },
            check = { check },
            stopApp = {
                stops++
                stopped()
            },
            restart = restart,
            createGraph = {
                graphs++
                damaged =
                    databases.current(
                        { DriverResult.Failed(IllegalStateException("[SQLITE_CORRUPT] malformed")) },
                        check,
                    )
                unusedGraph()
            },
        )
    }

    /** Once the launch is over. */
    private suspend fun TestScope.launched(restart: (() -> Unit)? = null) = launcher(restart).also { it.answered() }

    private val AppLauncher.closed
        get() = assertIs<AppStart.DatabaseClosed>(start.value)

    @Test
    fun aNewerDatabaseCreatesNoGraph() = runTest {
        answer = DatabaseOpening.Newer(stored = 8, supported = 7)

        assertIs<AppStart.DatabaseNewer>(launched().start.value)
        assertEquals(0, graphs)
    }

    @Test
    fun anOpenableDatabaseCreatesTheGraphOnceAndIsNotAskedForAgain() = runTest {
        answer = ready()
        val launcher = launched()
        val start = assertIs<AppStart.Ready>(launcher.start.value)
        val opened = mutableListOf<AppStart.Ready>()
        launcher.onOpened { opened += it }

        assertSame<AppStart>(start, launcher.askAgain())
        assertSame<AppStart>(start, launcher.tryAgain())

        assertEquals(listOf(start), opened)
        assertEquals(1, asked)
        assertEquals(1, graphs)
        assertTrue(start.launch.restoresState)
    }

    /**
     * A start of the mesh service by the system, or iOS woken for Bluetooth: nothing is made, nothing fails, and who
     * needs the app next opens it.
     */
    @Test
    fun aDatabaseThatIsNotGivenNowMakesNothingAndOpensLater() = runTest {
        val launcher = launched()
        val opened = mutableListOf<AppStart.Ready>()
        launcher.onOpened { opened += it }
        assertTrue(launcher.closed.opensLater)
        assertEquals(Why.NotNow, launcher.closed.launch.why)

        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        assertEquals(2, asked)
        assertEquals(0, graphs)

        answer = ready()
        val start = assertIs<AppStart.Ready>(launcher.askAgain())
        assertEquals(listOf(start), opened)
        assertEquals(1, graphs)
        assertTrue(start.launch.restoresState, "nothing was wiped in between")
        assertSame(
            start.launch,
            assertIs<AppStart.Ready>(launcher.start.value).launch,
            "one object, so no screen is made twice",
        )
    }

    @Test
    fun aDatabaseThatNobodyCanReadIsAskedForAgainOnlyByTheUser() = runTest {
        for (reason in Reason.entries) {
            answer = DatabaseOpening.Unreadable(reason)
            asked = 0
            val launcher = launched()

            val why =
                when (reason) {
                    Reason.PLAINTEXT -> Why.OlderVersion
                    Reason.DAMAGED_KEY -> Why.DamagedKey
                    Reason.NO_KEY,
                    Reason.WRONG_KEY_OR_DAMAGED_FILE -> Why.Unreadable
                }
            assertEquals(why, launcher.closed.launch.why)
            launcher.askAgain()
            assertEquals(1, asked)

            launcher.closed.launch.tryAgain()
            assertEquals(2, asked)
        }
        assertEquals(0, graphs)
    }

    @Test
    fun twoTriesAtOnceOpenOnce() = runTest {
        val launcher = launched()
        val gate = CompletableDeferred<Unit>()
        onOpen = { gate.await() }
        answer = ready()

        val first = async { launcher.tryAgain() }
        val second = async { launcher.tryAgain() }
        testScheduler.runCurrent()
        // Whoever has a time limit waits for the answer of that try only so long.
        val began = testScheduler.currentTime
        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        assertEquals(4_000, testScheduler.currentTime - began)
        gate.complete(Unit)

        assertSame(first.await(), second.await())
        assertEquals(2, asked, "the launch, and one try")
        assertEquals(1, graphs)
    }

    @Test
    fun nothingOpensWhileAnEraseRuns() = runTest {
        answer = DatabaseOpening.Unreadable(Reason.NO_KEY)
        val launcher = launched()
        val gate = CompletableDeferred<Unit>()
        stepRuns = { gate.await() }
        service.holdStarted()
        service.state.first { it is WipeState.Erasing }
        answer = ready()

        assertIs<AppStart.DatabaseClosed>(launcher.tryAgain())
        assertEquals(1, asked)
        assertEquals(0, graphs)
        gate.complete(Unit)
    }

    /** A store that blocks its thread, as KSafe does when the Keystore hangs. */
    @Test
    fun aStoreThatDoesNotAnswerIsNotGivenNowAndItsLateAnswerMakesNoGraph() = runTest {
        val hangs = CountDownLatch(1)
        val over = CompletableDeferred<Unit>()
        onOpen = {
            hangs.await()
            over.complete(Unit)
        }
        answer = ready()
        val launcher = launched()
        assertTrue(launcher.closed.opensLater)
        val before = TimeSource.Monotonic.markNow()
        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        assertTrue(before.elapsedNow() < 1.seconds, "nobody waits twice for a store that hangs")

        hangs.countDown()
        over.await()
        withContext(Dispatchers.Default) { delay(300) }
        assertTrue(launcher.closed.opensLater)
        assertEquals(0, graphs)

        onOpen = {}
        assertIs<AppStart.Ready>(launcher.tryAgain())
        assertEquals(1, graphs)
    }

    /** The key store hangs: whatever else runs on the main thread goes on. */
    @Test
    fun theLaunchLeavesTheMainThreadFreeAndEverybodyGetsItsOneAnswer() = runTest {
        val gate = CompletableDeferred<Unit>()
        onOpen = { gate.await() }
        answer = ready()
        val launcher = launcher()
        val opened = mutableListOf<AppStart.Ready>()
        launcher.onOpened { opened += it }
        val answers =
            listOf(
                async { launcher.askAgain() },
                async { launcher.answered() },
                async { launcher.askAgain() },
                async { launcher.tryAgain() },
            )
        testScheduler.runCurrent()
        assertNull(assertIs<AppStart.Opening>(launcher.start.value).launch, "nothing to show but the splash")
        assertTrue(answers.none { it.isCompleted })

        gate.complete(Unit)

        val start = assertIs<AppStart.Ready>(launcher.answered())
        assertEquals(List(4) { start }, answers.map { it.await() })
        assertEquals(listOf(start), opened)
        assertEquals(1, asked)
        assertEquals(1, graphs)
    }

    /** The key store waits for the caller: without that it may answer before the launcher is made. */
    @Test
    fun aCallerDuringALaunchThatEndsClosedAsksNotOnceMore() = runTest {
        val gate = CompletableDeferred<Unit>()
        onOpen = { gate.await() }
        val launcher = launcher()
        val caller = async { launcher.askAgain() }
        testScheduler.runCurrent()
        assertIs<AppStart.Opening>(launcher.start.value)

        gate.complete(Unit)
        assertIs<AppStart.DatabaseClosed>(caller.await())
        assertEquals(1, asked)
    }

    /** What a start by the system does when its time is over. The launch goes on for the next one. */
    @Test
    fun aCallerThatGivesUpDuringTheLaunchDoesNotEndIt() = runTest {
        val gate = CompletableDeferred<Unit>()
        onOpen = { gate.await() }
        answer = ready()
        val launcher = launcher()
        assertNull(withTimeoutOrNull(1_000) { launcher.askAgain() })

        gate.complete(Unit)
        assertIs<AppStart.Ready>(launcher.askAgain())
        assertEquals(1, asked)
    }

    @Test
    fun aResumedWipeThatTakesLongShowsC11AtItsWorkUntilTheAnswer() = runTest {
        marker.write()
        val gate = CompletableDeferred<Unit>()
        stepRuns = { gate.await() }
        answer = ready()
        val launcher = launcher()
        testScheduler.advanceTimeBy(900)
        assertNull(launcher.start.value.launch, "most wipes are over by then")
        testScheduler.advanceTimeBy(200)
        assertNotNull(assertIs<AppStart.Opening>(launcher.start.value).launch)
        val waits = async { launcher.askAgain() }
        testScheduler.runCurrent()
        // A finger on the screen that is not there yet starts nothing.
        service.holdStarted()
        assertIs<WipeState.Erasing>(service.state.value)
        assertFalse(waits.isCompleted)

        gate.complete(Unit)
        val start = assertIs<AppStart.Ready>(waits.await())
        assertFalse(start.launch.restoresState)
        assertEquals(1, graphs)
        testScheduler.advanceTimeBy(5_000)
        assertSame<AppStart>(start, launcher.start.value)
    }

    @Test
    fun aResumedWipeThatFailsLateEndsOnTheSameScreen() = runTest {
        marker.write()
        stepRuns = {
            delay(3_000)
            error("a folder that cannot be emptied")
        }
        val launcher = launcher()
        assertIs<AppStart.WipeUnfinished>(launcher.answered())
        assertIs<WipeState.Failed>(service.state.value)
        assertEquals(0, asked)
    }

    /** Apple goes on in the same process: a new graph, or the screen when the phone does not store a new key now. */
    @Test
    fun afterAWipeTheNextAppStartsWithNoScreensOfTheOldOne() = runTest {
        answer = ready()
        val launcher = launched()
        val opened = mutableListOf<AppStart.Ready>()
        launcher.onOpened { opened += it }

        answer = DatabaseOpening.TryAgain
        databaseExists = false
        launcher.openAfterWipe()
        assertTrue(launcher.closed.opensLater)
        assertEquals(Why.NotReady, launcher.closed.launch.why, "no messages are there to speak of")

        answer = ready()
        val start = assertIs<AppStart.Ready>(launcher.askAgain())
        assertFalse(start.launch.restoresState)
        assertEquals(2, opened.size)
        assertEquals(2, graphs)
    }

    /** Apple: "Try again" runs, C11 comes over it by the quick action, and the wipe is done before the try is. */
    @Test
    fun aTryThatOutlastsAWipeMakesNoSecondGraph() = runTest {
        answer = DatabaseOpening.TryAgain
        val launcher = launched()
        answer = ready()
        val release = CompletableDeferred<Unit>()
        onOpen = { release.await() }

        val old = async { launcher.tryAgain() }
        testScheduler.runCurrent()
        val wiped = async { launcher.openAfterWipe() }
        testScheduler.runCurrent()
        assertIs<AppStart.Opening>(launcher.start.value, "nobody gets the app that was wiped")
        // The try gets its answer only now, and the next app waits for the end of it.
        release.complete(Unit)
        wiped.await()
        val next = assertIs<AppStart.Ready>(launcher.start.value)

        assertSame<AppStart>(next, old.await())
        assertSame<AppStart>(next, launcher.start.value)
        assertEquals(1, graphs)
        assertFalse(next.launch.restoresState)
    }

    @Test
    fun aLaunchThatFinishedAWipeAndOpensLaterRestoresNothing() = runTest {
        marker.write()
        val launcher = launched()
        assertTrue(launcher.closed.opensLater)

        answer = ready()
        assertFalse(assertIs<AppStart.Ready>(launcher.askAgain()).launch.restoresState)
    }

    private fun meetDamage() = assertIs<DriverResult.Failed>(checkNotNull(damaged).create()).cause

    /** An app that ran until its database was found damaged. */
    private suspend fun TestScope.damagedLauncher(restart: (() -> Unit)? = null): AppLauncher {
        answer = ready()
        val launcher = launched(restart)
        read = { FileCondition.Damaged }
        meetDamage()
        testScheduler.advanceTimeBy(20_000)
        assertEquals(Why.Damaged, launcher.closed.launch.why)
        return launcher
    }

    @Test
    fun aDamagedDatabaseClosesTheApp() = runTest {
        answer = ready()
        val launcher = launched()
        val app = launcher.start.value
        var ended = 0
        launcher.onOpened(closed = { ended++ }) {}
        read = { FileCondition.Damaged }
        val radio = radios.current()
        stopped = {
            assertIs<CancellationException>(meetDamage(), "the database is sealed before anything else ends")
            assertSame(app, launcher.start.value, "the screen comes last")
        }

        meetDamage()
        testScheduler.advanceTimeBy(4_000)
        assertSame(app, launcher.start.value, "found once is not enough")
        assertEquals(0, stops)
        testScheduler.advanceTimeBy(20_000)

        assertEquals(Why.Damaged, launcher.closed.launch.why)
        assertFalse(launcher.closed.opensLater, "a start by the system does not open it")
        assertEquals(1, stops)
        assertEquals(1, ended)
        assertEquals(WriteResult.Disconnected, radio.write(RadioDeviceRef.Remote("a"), ByteArray(1)))

        // The next start by the system, or the next screen.
        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        assertEquals(1, asked)
        assertEquals(1, graphs)
    }

    @Test
    fun aFaultThatPassesChangesNothing() = runTest {
        answer = ready()
        val launcher = launched()
        read = { FileCondition.Whole }
        meetDamage()
        testScheduler.advanceTimeBy(60_000)

        assertIs<AppStart.Ready>(launcher.start.value)
        assertEquals(0, stops)
    }

    @Test
    fun aTryReadsTheWholeFileAndOpensUnlessItIsDamagedStill() = runTest {
        for (condition in FileCondition.entries) {
            graphs = 0
            val launcher = damagedLauncher()
            val screen = launcher.start.value
            var reads = 0
            read = {
                reads++
                assertEquals(1, graphs, "nothing uses the file before the check is done")
                condition
            }

            val next = launcher.tryAgain()

            if (condition == FileCondition.Damaged) {
                assertSame(screen, next)
                assertEquals(2, reads)
                assertEquals(1, graphs)
            } else {
                assertTrue(assertIs<AppStart.Ready>(next).launch.restoresState, "nothing was wiped")
                assertEquals(2, graphs)
                assertIs<IllegalStateException>(meetDamage(), "a gate that is open")
                // The new one is watched as the first was.
                read = { FileCondition.Damaged }
                testScheduler.advanceTimeBy(20_000)
                assertEquals(Why.Damaged, launcher.closed.launch.why)
            }
        }
    }

    /**
     * The key store may refuse now, or the first page is gone too: it does not get better by another screen, and a
     * later start must not open the file without the check.
     */
    @Test
    fun aDamagedDatabaseThatDoesNotOpenStaysDamaged() = runTest {
        val launcher = damagedLauncher()
        val screen = launcher.start.value
        read = { fail("there is no key to read it with") }
        for (found in listOf(DatabaseOpening.TryAgain, DatabaseOpening.Unreadable(Reason.WRONG_KEY_OR_DAMAGED_FILE))) {
            answer = found
            assertSame(screen, launcher.tryAgain())
        }
        assertEquals(1, graphs)
    }

    /** Android has one graph for each process. */
    @Test
    fun whereTheProcessStartsAnewNoSecondGraphIsMade() = runTest {
        var restarts = 0
        val launcher = damagedLauncher(restart = { restarts++ })
        launcher.tryAgain()
        assertEquals(0, restarts, "damaged still")

        read = { FileCondition.Whole }
        launcher.tryAgain()

        assertEquals(1, restarts)
        assertEquals(1, graphs)
        assertIs<AppStart.DatabaseClosed>(launcher.start.value)
    }

    /** C11 is open: whoever asked for the try takes it back. */
    @Test
    fun aTryThatIsTakenBackEndsTheCheckAndRestartsNothing() = runTest {
        var restarts = 0
        val launcher = damagedLauncher(restart = { restarts++ })
        val screen = launcher.start.value
        val began = CompletableDeferred<Unit>()
        var ended = false
        read = {
            began.complete(Unit)
            try {
                delay(10_000)
                FileCondition.Whole
            } finally {
                ended = true
            }
        }
        val trying = launch { launcher.tryAgain() }
        began.await()
        testScheduler.advanceTimeBy(9_000)
        trying.cancel()
        testScheduler.advanceTimeBy(60_000)

        assertTrue(ended)
        assertEquals(0, restarts)
        assertSame(screen, launcher.start.value)

        launcher.tryAgain()
        assertEquals(1, restarts, "the next one is not blocked")
    }

    /** The file goes away under the check, and it must not hold up the wipe. */
    @Test
    fun aHoldEndsTheCheckOfATryAndNothingOpens() = runTest {
        val launcher = damagedLauncher()
        val screen = launcher.start.value
        val began = CompletableDeferred<Unit>()
        var ended = false
        read = {
            began.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                ended = true
            }
        }
        val trying = async { launcher.tryAgain() }
        began.await()

        service.holdStarted()

        assertSame(screen, trying.await())
        assertTrue(ended)
        assertEquals(1, graphs)
    }

    @Test
    fun aWipeDuringTheFirstCheckEndsItAndNoScreenComes() = runTest {
        answer = ready()
        val launcher = launched()
        val app = launcher.start.value
        var ended = false
        read = {
            try {
                awaitCancellation()
            } finally {
                ended = true
            }
        }
        stepRuns = { databases.seal() }
        meetDamage()
        testScheduler.advanceTimeBy(1_000)
        assertFalse(ended)

        service.holdStarted()
        testScheduler.advanceTimeBy(60_000)

        assertTrue(ended)
        assertEquals(WipeState.Idle, service.state.value, "the wipe is done")
        assertSame(app, launcher.start.value)
        assertEquals(0, stops)
    }

    /** C11 does not go away under the finger; what the app still does over the damaged file ends at once. */
    @Test
    fun theScreenWaitsForAHoldThatMayStillEnd() = runTest {
        answer = ready()
        val launcher = launched()
        read = { FileCondition.Damaged }
        meetDamage()
        testScheduler.advanceTimeBy(4_000)
        service.countdownStarted()
        testScheduler.advanceTimeBy(3_000)

        assertEquals(1, stops)
        assertIs<CancellationException>(meetDamage())
        assertIs<AppStart.Ready>(launcher.start.value)

        service.countdownCancelled()
        testScheduler.advanceTimeBy(1)
        assertEquals(Why.Damaged, launcher.closed.launch.why)
    }

    /** A stand-in nobody uses: the gate only hands on what the tree will need. */
    private fun unusedGraph(): AppGraph = proxy { name ->
        when (name) {
            "getRootComponentFactory" -> RootComponent.Factory { _, _ -> fail("the gate makes no screen") }
            "getWipeService" -> service
            else -> fail("the gate must not use the graph ($name)")
        }
    }

    private inline fun <reified T : Any> proxy(crossinline answer: (String) -> Any): T =
        java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T
}
