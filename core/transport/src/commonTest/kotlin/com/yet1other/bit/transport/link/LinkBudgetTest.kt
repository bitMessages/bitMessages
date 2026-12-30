package com.yet1other.bit.transport.link

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** The central budget is an input of the link manager (phase 3, decision 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkBudgetTest {

    @Test
    fun theCentralBudgetIsAnInputAndOneByDefault() = runTest {
        fun centrals(budget: LinkBudget?): Int {
            val radio = PairAir(backgroundScope) { currentTime }.central
            val clock = MonotonicClock { currentTime }
            val random = RandomBytes { ByteArray(it) }
            val links =
                if (budget == null) {
                    DefaultLinkManager(PeerId(1), radio, backgroundScope, clock, random)
                } else {
                    DefaultLinkManager(PeerId(1), radio, backgroundScope, clock, random, budget = budget)
                }
            links.start()
            repeat(5) { radio.deliver(RadioEvent.Discovered(RadioDeviceRef.Remote("r$it"))) }
            testScheduler.runCurrent()
            return links.state.value.links.size
        }
        assertEquals(1, centrals(null))
        assertEquals(3, centrals(LinkBudget(central = 3)))
    }
}
