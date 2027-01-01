package com.yet1other.bit.common.call

/**
 * Whether the links of this phone take the sound it sends: more than [maxPercent] of the packets of the last [windowMs]
 * were dropped. Judges nothing before [MIN_PACKETS]. Used by one coroutine at a time.
 */
class LossMeter(private val windowMs: Long, private val maxPercent: Int) {
    private class Slice(val startMs: Long, var packets: Int = 0, var dropped: Int = 0)

    private val slices = ArrayDeque<Slice>()

    fun sent(dropped: Boolean, now: Long) {
        val last = slices.lastOrNull()?.takeIf { now - it.startMs < windowMs / SLICES }
        val slice = last ?: Slice(now).also(slices::addLast)
        slice.packets++
        if (dropped) slice.dropped++
    }

    fun isOver(now: Long): Boolean {
        while (slices.isNotEmpty() && now - slices.first().startMs >= windowMs) slices.removeFirst()
        val packets = slices.sumOf { it.packets }
        return packets >= MIN_PACKETS && slices.sumOf { it.dropped } * 100 > packets * maxPercent
    }

    private companion object {
        const val SLICES = 10
        const val MIN_PACKETS = 40
    }
}
