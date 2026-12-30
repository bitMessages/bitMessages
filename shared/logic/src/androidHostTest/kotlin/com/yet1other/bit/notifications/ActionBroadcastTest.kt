package com.yet1other.bit.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ActionBroadcastTest {
    private val log = mutableListOf<String>()
    private var locked = false
    private var stored = {}
    private var meshRuns = {}

    private fun TestScope.answer() {
        ActionBroadcast(
                CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
                { locked },
                finish = { log += "finish" },
            )
            .answer(
                unlockLimit = 2.seconds,
                refused = { done ->
                    log += "refused"
                    done()
                },
                work =
                    listOf(
                        { done ->
                            log += "reply"
                            stored = done
                        },
                        { done ->
                            log += "mesh"
                            meshRuns = done
                        },
                    ),
            )
    }

    /** In a process that starts for the action the reply is stored long before the mesh can take it out. */
    @Test
    fun itLastsUntilTheReplyIsStoredAndTheMeshRuns() = runTest {
        answer()
        stored()
        runCurrent()
        assertEquals(listOf("reply", "mesh"), log)

        meshRuns()
        assertEquals(listOf("reply", "mesh", "finish"), log)

        advanceTimeBy(10.seconds)
        assertEquals(1, log.count { it == "finish" })
    }

    @Test
    fun itEndsBeforeTheSystemLosesPatienceAndOnlyOnce() = runTest {
        answer()
        advanceTimeBy(7_999.milliseconds)
        assertEquals(listOf("reply", "mesh"), log)

        advanceTimeBy(2.milliseconds)
        assertEquals(listOf("reply", "mesh", "finish"), log)

        stored()
        meshRuns()
        runCurrent()
        assertEquals(1, log.count { it == "finish" })
    }

    @Test
    fun itWaitsForTheUnlockTheSystemAskedFor() = runTest {
        locked = true
        answer()
        advanceTimeBy(500.milliseconds)
        assertEquals(emptyList(), log)

        locked = false
        advanceTimeBy(101.milliseconds)
        assertEquals(listOf("reply", "mesh"), log)
    }

    /** [show]: what draws "Not sent" for a reply that nobody could store. */
    private fun TestScope.answerLost(show: suspend () -> Unit) {
        val broadcast =
            ActionBroadcast(
                CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
                { locked },
                finish = { log += "finish" },
            )
        broadcast.answer(
            unlockLimit = 2.seconds,
            refused = { it() },
            work = listOf({ done -> broadcast.telling(done, show) }),
        )
    }

    @Test
    fun aLostReplyEndsItOnlyAfterTheNotification() = runTest {
        answerLost {
            delay(1.seconds) // The text is read.
            log += "notification"
        }
        advanceTimeBy(999.milliseconds)
        assertEquals(emptyList(), log)

        advanceTimeBy(10.seconds)
        assertEquals(listOf("notification", "finish"), log)
    }

    @Test
    fun aLostReplyEndsItOnceAlsoWhenItsTextCannotBeRead() = runTest {
        answerLost { throw IllegalStateException("no such file") }
        assertEquals(listOf("finish"), log)

        advanceTimeBy(10.seconds)
        assertEquals(listOf("finish"), log)
    }

    @Test
    fun aLostReplyWhoseTextNeverComesEndsItInTime() = runTest {
        answerLost { awaitCancellation() }
        advanceTimeBy(8_001.milliseconds)
        assertEquals(listOf("finish"), log)
    }

    @Test
    fun aPhoneThatStaysLockedIsRefused() = runTest {
        locked = true
        answer()
        advanceTimeBy(1_999.milliseconds)
        assertEquals(emptyList(), log)

        advanceTimeBy(2.milliseconds)
        assertEquals(listOf("refused", "finish"), log)
    }

    /** The launch hangs: "Not sent" has to come before the broadcast is over, also when the unlock took its time. */
    @Test
    fun aLaunchWithNoAnswerLeavesTimeToSaySo() = runTest {
        locked = true
        lateinit var broadcast: ActionBroadcast
        broadcast =
            ActionBroadcast(
                CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
                { locked },
                finish = { log += "finish" },
                time = testScheduler.timeSource,
            )
        broadcast.answer(
            unlockLimit = 5.seconds,
            refused = { log += "refused" },
            work =
                listOf { done ->
                    broadcast.withLaunch<String>({ awaitCancellation() }) {
                        log += "answer $it"
                        broadcast.telling(done) { delay(500) }
                    }
                },
        )
        advanceTimeBy(4.seconds)
        locked = false
        advanceTimeBy(2_999.milliseconds)
        assertEquals(emptyList(), log)

        advanceTimeBy(2.milliseconds)
        assertEquals(listOf("answer null"), log)
        advanceTimeBy(501.milliseconds)
        assertEquals(listOf("answer null", "finish"), log)
    }
}
