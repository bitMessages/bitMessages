package com.yet1other.bit.data.live

import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.messaging.LiveStream
import com.yet1other.bit.messaging.model.LiveSender as MeshLiveSender
import com.yet1other.bit.messaging.model.LiveStreamEvent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** [LiveSource] over the mesh's [LiveStream]: a plain `map`, so collecting it subscribes to the stream at once. */
@Inject
internal class MeshLiveSource(private val stream: LiveStream) : LiveSource {

    override val events: Flow<LiveEvent> = stream.events.map { it.toLiveEvent() }

    override val area: Flow<LiveArea> =
        stream.around.map { LiveArea(it.inArea, it.overOthers, it.bluetoothOn, it.clockDiffers) }

    override suspend fun broadcast(message: LiveOutgoing): Boolean =
        stream.broadcast(message.messageId, message.text, message.replyTo)
}

private fun LiveStreamEvent.toLiveEvent(): LiveEvent =
    when (this) {
        is LiveStreamEvent.AreaChanged -> LiveEvent.AreaChanged(inArea, stopped)
        is LiveStreamEvent.Joined -> LiveEvent.Joined(sender.toLiveSender())
        is LiveStreamEvent.Message -> LiveEvent.Message(sender.toLiveSender(), messageId, text, replyTo, sentAtMs)
    }

private fun MeshLiveSender.toLiveSender() = LiveSender(fingerprint, nickname, avatarSeed)
