package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.audio.SpeechFormat

/** Fills what is missing with the last sound again, which fades to silence within [CallLimits.FADE_MS]. */
internal class GapFiller {
    private var last = ShortArray(SpeechFormat.FRAME_SAMPLES)
    private var filled = 0

    fun heard(frame: ShortArray) {
        last = frame
        filled = 0
    }

    fun fill(): ShortArray {
        val all = CallLimits.FADE_MS / SpeechFormat.FRAME_MS * last.size
        val from = filled
        filled = (filled + last.size).coerceAtMost(all)
        if (from == all) return ShortArray(last.size)
        return ShortArray(last.size) { (last[it] * (all - from - it).coerceAtLeast(0) / all).toShort() }
    }
}
