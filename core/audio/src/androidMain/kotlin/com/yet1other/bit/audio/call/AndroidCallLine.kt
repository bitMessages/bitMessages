package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.call.CallLine
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.Flow

/** [route] null: the line only listens, where the phone plays everything else. */
internal class AndroidCallLine(
    override val microphone: Flow<ShortArray>,
    private val speaker: SpeechSpeaker,
    private val route: CallRoute?,
    private val onClose: () -> Unit,
) : CallLine {
    private val closed = AtomicBoolean()

    // A release of the AudioTrack while it takes a frame is not allowed.
    private val playing = Any()

    override fun play(frame: ShortArray) {
        synchronized(playing) { if (!closed.get()) speaker.play(frame) }
    }

    override fun setSpeaker(on: Boolean) {
        if (!closed.get()) route?.setSpeaker(on)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(playing) { speaker.close() }
        route?.giveBack()
        onClose()
    }
}
