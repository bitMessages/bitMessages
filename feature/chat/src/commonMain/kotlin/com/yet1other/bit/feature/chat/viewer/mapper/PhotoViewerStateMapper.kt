package com.yet1other.bit.feature.chat.viewer.mapper

import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.mapper.momentOf
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent
import com.yet1other.bit.feature.chat.viewer.store.PhotoViewerStore
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal fun PhotoViewerStore.State.toModel(
    peer: PeerName,
    canForward: Boolean,
    zone: TimeZone,
    now: Instant,
): PhotoViewerComponent.Model {
    val today = now.toLocalDateTime(zone).date
    return PhotoViewerComponent.Model(
        photos = photos.mapNotNull { message -> message.toPhoto(peer) { momentOf(it, zone, today) } },
        current = current,
        canForward = canForward,
        busy = busy,
    )
}

private fun ChatMessage.toPhoto(
    peer: PeerName,
    moment: (Instant) -> com.yet1other.bit.feature.chat.Moment,
): PhotoViewerComponent.Photo? = photo?.let {
    PhotoViewerComponent.Photo(
        key,
        it.width,
        it.height,
        it.blurhash,
        sender = peer.takeIf { !mine },
        sentAt = moment(at),
        caption = text,
    )
}
