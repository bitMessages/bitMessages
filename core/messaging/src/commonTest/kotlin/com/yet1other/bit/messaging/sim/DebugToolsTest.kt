package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest

/** The runtime's debug tools reach the link manager of the current run. */
@OptIn(ExperimentalCoroutinesApi::class)
class DebugToolsTest {

    @Test
    fun forceStuckReopenReachesTheLinkManagerOfTheCurrentRun() =
        runTest(timeout = 1.minutes) {
            val calls = mutableListOf<Pair<Int, Boolean>>()
            var runs = 0
            val air = SimAir(backgroundScope, 5) { testScheduler.currentTime }
            val node =
                SimNode(
                    "A",
                    air,
                    this,
                    5 * 31 + 1,
                    wrapLinks = { real ->
                        val run = ++runs
                        object : LinkManager by real {
                            override fun debugForceStuckReopen(enabled: Boolean) {
                                calls += run to enabled
                                real.debugForceStuckReopen(enabled)
                            }
                        }
                    },
                )
            node.start()

            node.runtime.debugForceStuckReopen(true)
            node.runtime.debugForceStuckReopen(false)
            assertEquals(listOf(1 to true, 1 to false), calls)

            // An app restart builds a new link manager; the call goes to it, not to the dead one.
            node.kill()
            node.start()
            node.runtime.debugForceStuckReopen(true)
            assertEquals(listOf(1 to true, 1 to false, 2 to true), calls)
            node.kill()
        }
}
