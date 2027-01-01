package com.yet1other.bit.audio.call

import com.yet1other.bit.audio.AudioGate
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Voice notes give way to a call: the one that plays or is recorded ends, and none starts before the line closes. */
internal class RoomForCalls(
    private val platform: CallAudio,
    private val gate: AudioGate,
    private val main: CoroutineDispatcher,
) : CallAudio by platform {

    /** Not cancellable: a line that is open already has to reach whoever closes it. */
    override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? =
        withContext(NonCancellable) {
            if (!withContext(main) { gate.giveWay() }) return@withContext null
            var line: CallLine? = null
            try {
                line = platform.open(listen, speaker)
            } finally {
                if (line == null) gate.takeBack()
            }
            line?.let { LineWithRoom(it, gate) }
        }
}

@OptIn(ExperimentalAtomicApi::class)
private class LineWithRoom(private val line: CallLine, private val gate: AudioGate) : CallLine by line {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        line.close()
        gate.takeBack()
    }
}
