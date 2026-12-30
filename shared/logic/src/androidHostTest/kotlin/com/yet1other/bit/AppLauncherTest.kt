package com.yet1other.bit

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DatabaseOpening.Reason
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.MemoryMarker
import com.yet1other.bit.wipe.QuietRadio
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import com.yet1other.bit.wipe.WipeSteps
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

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

    private fun TestScope.launcher(): AppLauncher {
        val steps = object : WipeSteps {
            override suspend fun stopRuntime() = stepRuns()
            override suspend fun eraseKeys() = Unit
            override suspend fun eraseDatabase() = Unit
            override suspend fun eraseFiles() = Unit
            override suspend fun clearSystemTraces() = Unit
        }
        service = DefaultWipeService(marker, steps, backgroundScope, MonotonicClock { testScheduler.currentTime }) {}
        return AppLauncher(
            wipe = service,
            radios = RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default)),
            databases = DatabaseSwitch(),
            keyCalls = StoreCalls(),
            open = {
                asked++
                onOpen()
                answer
            },
            databaseExists = { databaseExists },
            createGraph = { graphs++; unusedGraph() },
        )
    }

    private val AppLauncher.closed get() = assertIs<AppStart.DatabaseClosed>(start.value)

    @Test
    fun aNewerDatabaseCreatesNoGraph() = runTest {
        answer = DatabaseOpening.Newer(stored = 8, supported = 7)

        assertEquals(AppStart.DatabaseNewer, launcher().start.value)
        assertEquals(0, graphs)
    }

    @Test
    fun anOpenableDatabaseCreatesTheGraphOnceAndIsNotAskedForAgain() = runTest {
        answer = ready()
        val launcher = launcher()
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

    /** A start of the mesh service by the system, or iOS woken for Bluetooth: nothing is made, nothing fails, and who needs the app next opens it. */
    @Test
    fun aDatabaseThatIsNotGivenNowMakesNothingAndOpensLater() = runTest {
        val launcher = launcher()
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
        assertSame(start.launch, assertIs<AppStart.Ready>(launcher.start.value).launch, "one object, so no screen is made twice")
    }

    @Test
    fun aDatabaseThatNobodyCanReadIsAskedForAgainOnlyByTheUser() = runTest {
        for (reason in Reason.entries) {
            answer = DatabaseOpening.Unreadable(reason)
            asked = 0
            val launcher = launcher()

            val why = when (reason) {
                Reason.PLAINTEXT -> Why.OlderVersion
                Reason.DAMAGED_KEY -> Why.DamagedKey
                Reason.NO_KEY, Reason.WRONG_KEY_OR_DAMAGED_FILE -> Why.Unreadable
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
        val launcher = launcher()
        val gate = CompletableDeferred<Unit>()
        onOpen = { gate.await() }
        answer = ready()

        val first = async { launcher.tryAgain() }
        val second = async { launcher.tryAgain() }
        testScheduler.runCurrent()
        // On the thread that the try needs: it must not wait for it.
        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        gate.complete(Unit)

        assertSame(first.await(), second.await())
        assertEquals(2, asked, "the launch, and one try")
        assertEquals(1, graphs)
    }

    @Test
    fun nothingOpensWhileAnEraseRuns() = runTest {
        answer = DatabaseOpening.Unreadable(Reason.NO_KEY)
        val launcher = launcher()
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
        val launcher = launcher()
        assertTrue(launcher.closed.opensLater)
        val before = TimeSource.Monotonic.markNow()
        assertIs<AppStart.DatabaseClosed>(launcher.askAgain())
        assertTrue(before.elapsedNow() < 1.seconds, "the main thread waits only once for a store that hangs")

        hangs.countDown()
        over.await()
        withContext(Dispatchers.Default) { delay(300) }
        assertTrue(launcher.closed.opensLater)
        assertEquals(0, graphs)

        onOpen = {}
        assertIs<AppStart.Ready>(launcher.tryAgain())
        assertEquals(1, graphs)
    }

    /** Apple goes on in the same process: a new graph, or the screen when the phone does not store a new key now. */
    @Test
    fun afterAWipeTheNextAppStartsWithNoScreensOfTheOldOne() = runTest {
        answer = ready()
        val launcher = launcher()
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
        val launcher = launcher()
        answer = ready()
        val release = CompletableDeferred<Unit>()
        onOpen = { release.await() }

        val old = async { launcher.tryAgain() }
        testScheduler.runCurrent()
        // The try asks on a thread of its own and gets its answer only now, while this thread goes straight on to the wipe, which waits for that
        // answer itself. Nothing suspends in between, so the try cannot get this thread before the wipe is done.
        release.complete(Unit)
        launcher.openAfterWipe()
        val next = assertIs<AppStart.Ready>(launcher.start.value)

        assertSame<AppStart>(next, old.await())
        assertSame<AppStart>(next, launcher.start.value)
        assertEquals(1, graphs)
        assertFalse(next.launch.restoresState)
    }

    @Test
    fun aLaunchThatFinishedAWipeAndOpensLaterRestoresNothing() = runTest {
        marker.write()
        val launcher = launcher()
        assertTrue(launcher.closed.opensLater)

        answer = ready()
        assertFalse(assertIs<AppStart.Ready>(launcher.askAgain()).launch.restoresState)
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
        java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T
}
