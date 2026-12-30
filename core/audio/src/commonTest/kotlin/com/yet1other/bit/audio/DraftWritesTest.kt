package com.yet1other.bit.audio

import kotlin.concurrent.Volatile
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/**
 * The stop of the files that the voice notes write (ADR-052 amendment 1, rule 8). [AudioGateTest] has the refusal after
 * it.
 */
class DraftWritesTest {

    @Volatile private var started = false

    @Volatile private var finished = false

    /**
     * On real threads: a write that is running when the wipe starts is on the disk before the wipe goes on to the
     * files.
     */
    @Test
    fun theStopWaitsForAWriteThatIsRunning() = runTest {
        val writes = DraftWrites()
        withContext(Dispatchers.Default) {
            val writing = async {
                writes.write {
                    started = true
                    val begun = TimeSource.Monotonic.markNow()
                    while (begun.elapsedNow() < 200.milliseconds) Unit
                    finished = true
                }
            }
            while (!started) delay(1)

            writes.shutDown()

            assertTrue(finished, "the file is whole, so the wipe that empties the folder next finds it")
            assertTrue(writing.await())
        }
    }

    @Test
    fun aWriteThatThrowsIsFalseAndTheNextOneRuns() {
        val writes = DraftWrites()

        assertFalse(writes.write { throw IllegalStateException("disk full") })
        assertTrue(writes.write {})
    }
}
