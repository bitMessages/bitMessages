package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.SpeechWant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechWantTest {

    @Test
    fun aWishForSoundReachesTheNeighbor() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val from = air.Phone(air.central, PeerId(1)).links
        val to = air.Phone(air.peripheral, PeerId(2)).links
        val wants = ArrayList<SpeechWant>()
        backgroundScope.launch { to.speechWants.collect { wants += it } }
        while (from.links.value.isEmpty() || to.links.value.isEmpty()) advanceTimeBy(10)

        val link = from.links.value.keys.single()
        from.sendSpeechWant(link, talkId = 7, on = true)
        from.sendSpeechWant(link, talkId = 7, on = false)
        advanceTimeBy(200)

        val back = to.links.value.keys.single()
        assertEquals(listOf(SpeechWant(back, 7, true), SpeechWant(back, 7, false)), wants)
        assertEquals(SendResult.LinkGone, from.sendSpeechWant(LinkId(999), 7, true))
    }
}
