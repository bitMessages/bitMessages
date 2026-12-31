package com.yet1other.bit.messaging.live

import com.yet1other.bit.messaging.model.LiveSender
import com.yet1other.bit.messaging.model.LiveStreamEvent
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveQueueTest {
    private fun sender(n: Int) = LiveSender(PeerId(n.toLong()), ByteArray(16), "$n", avatarSeed = null)

    private fun LiveQueue.say(n: Int, text: String) =
        text(LiveStreamEvent.Message(sender(n), ByteArray(16), text, null, 0))

    private fun LiveQueue.drain(): List<String> = generateSequence {
        next()
    }
        .flatten()
        .map {
            when (it) {
                is LiveStreamEvent.AreaChanged -> "area ${it.inArea}"
                is LiveStreamEvent.Joined -> "joined ${it.sender.nickname}"
                is LiveStreamEvent.Message -> "${it.sender.nickname}: ${it.text}"
            }
        }
        .toList()

    @Test
    fun oneSenderKeepsAtMost32AndLeavesRoomForOthers() {
        val queue = LiveQueue()
        for (i in 1..300) queue.say(1, "a$i")
        for (i in 1..10) queue.say(2, "b$i")

        assertEquals(268, queue.dropped)
        assertEquals((1..32).map { "1: a$it" } + (1..10).map { "2: b$it" }, queue.drain())
        queue.say(1, "again")
        assertEquals(listOf("1: again"), queue.drain(), "room again once taken")
    }

    @Test
    fun atMost256TextsWaitInAll() {
        val queue = LiveQueue()
        for (peer in 1..10) for (i in 1..32) queue.say(peer, "$i")

        assertEquals(64, queue.dropped)
        assertEquals(256, queue.drain().size)
    }

    @Test
    fun comingsAndGoingsPassTheFullTextQueueInOrder() {
        val queue = LiveQueue(maxTexts = 1)
        queue.came(sender(1))
        queue.say(1, "x")
        queue.say(1, "dropped")
        queue.came(sender(2))
        queue.left(PeerId(1))
        queue.left(PeerId(2))

        assertEquals(listOf("area 1", "joined 1", "1: x", "area 2", "joined 2", "area 1", "area 0"), queue.drain())
    }

    @Test
    fun cyclingPeersDoNotGrowTheQueueForever() {
        val queue = LiveQueue()
        queue.came(sender(1))
        queue.say(1, "first")
        // A throwaway identity on every short link, while the collector hangs.
        for (n in 2..20_000) {
            queue.came(sender(n))
            queue.left(PeerId(n.toLong()))
            assertTrue(queue.size <= 260, "${queue.size} wait")
        }
        queue.say(1, "last")
        queue.came(sender(20_001))

        val events = queue.drain()
        assertEquals(listOf("area 1", "joined 1", "1: first"), events.take(3))
        assertEquals(listOf("1: last", "area 2", "joined 20001"), events.takeLast(3))
    }

    @Test
    fun mergingKeepsTheResultOfEachStretchBetweenTexts() {
        val queue = LiveQueue(maxArea = 4)
        queue.came(sender(1))
        assertEquals(listOf("area 1", "joined 1"), queue.drain())

        queue.left(PeerId(1)) // left and back: still counted, no second line
        queue.came(sender(1))
        queue.came(sender(2)) // new
        queue.say(2, "x")
        queue.left(PeerId(1)) // left after the text: stays after it
        queue.left(PeerId(2))

        assertEquals(listOf("area 2", "joined 2", "2: x", "area 1", "area 0"), queue.drain())
    }
}
