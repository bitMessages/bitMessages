package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals

class CallsAroundTest {
    private val anna = PeerId(0x0101010101010101)
    private val sam = PeerId(0x0202020202020202)
    private val near = mapOf(anna to true, sam to false)

    @Test
    fun whoIsNearWithAnAppThatKnowsCallsCanBeCalled() {
        val around = CallsAround(CallSupport.Yes, meshOn = true, near)

        assertEquals(CallReach.Ready, around.reach(anna))
        assertEquals(CallReach.TheyCannot, around.reach(sam))
        assertEquals(CallReach.NotInRange, around.reach(PeerId(0x0303030303030303)))
    }

    @Test
    fun whatIsWrongHereIsSaidFirst() {
        assertEquals(CallReach.MeshOff, CallsAround(CallSupport.Yes, meshOn = false, near).reach(sam))
        assertEquals(CallReach.ThisPhoneCannot, CallsAround(CallSupport.No, meshOn = false, near).reach(anna))
    }

    @Test
    fun aBuildWithoutCallsSaysNothingElse() {
        assertEquals(CallReach.Off, CallsAround(CallSupport.Off, meshOn = true, near).reach(anna))
    }
}
