package com.yet1other.bit.mesh

import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest

/**
 * [BroadcastRelaySimTest.sixteenPhonesGetEverythingForAtMost60PercentOfAPlainFlood] in three rooms by chance, with slow
 * air. On the JVM only: it took up to 236 s on the iOS simulator, and it runs the same common code as the circle there.
 */
class BroadcastRoomSimTest {

    /** Sixteen phones in a room: each in range of the nearest ones, about 6 links each. */
    private fun room(seed: Int): Set<Pair<Int, Int>> {
        val random = Random(seed)
        while (true) {
            val at = List(16) { random.nextDouble() to random.nextDouble() }
            val pairs =
                (0 until 16)
                    .flatMap { a -> (0 until a).map { it to a } }
                    .sortedBy { (a, b) -> hypot(at[a].first - at[b].first, at[a].second - at[b].second) }
                    .take(48)
            val reached = hashSetOf(0)
            repeat(16) {
                for ((a, b) in pairs) if (a in reached || b in reached) {
                    reached += a
                    reached += b
                }
            }
            val degrees = (0 until 16).map { n -> pairs.count { (a, b) -> a == n || b == n } }
            if (reached.size == 16 && degrees.max() <= 8) return pairs.toSet()
        }
    }

    @Test
    fun sixteenPhonesInARoomToo() =
        runTest(timeout = 5.minutes) {
            for (seed in 1..3) costOfSixteen("room $seed, slow air", room(seed), 30..150, 30)
        }
}
