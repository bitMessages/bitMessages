package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits

/** Who of a call in a group speaks now, by how loud they are: one bit for each place (ADR-065). */
internal class SpeakingPlaces {
    private val loudAt = LongArray(CallLimits.GROUP_PEOPLE) { NEVER }

    fun heard(place: Int, frame: ShortArray, now: Long) {
        if (SpeechMixer.level(frame) > CallLimits.SPEAKING_LEVEL) loudAt[place] = now
    }

    /** The next person in the place did not speak yet. */
    fun left(place: Int) {
        loudAt[place] = NEVER
    }

    fun at(now: Long): Int =
        loudAt.foldIndexed(0) { place, mask, at ->
            if (now - at < CallLimits.SPEAKING_HOLD_MS) mask or (1 shl place) else mask
        }

    private companion object {
        const val NEVER = Long.MIN_VALUE / 2
    }
}
