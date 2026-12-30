package com.yet1other.bit.domain.live

import com.yet1other.bit.domain.chat.model.ChatId
import kotlinx.coroutines.flow.Flow

/**
 * [inArea]: other phones in the area now, those with a direct link. 0 = out of the area. [overOthers]: phones that can
 * be reached now only through other phones; none of them is also in [inArea]. [bluetoothOn]: the switch of this phone's
 * Bluetooth; null while it is not known, also when the mesh does not run. Only with true does a 0 mean that nobody is
 * there.
 */
data class LiveArea(val inArea: Int, val overOthers: Int = 0, val bluetoothOn: Boolean?)

/**
 * The Live area beside its chat, as [com.yet1other.bit.domain.saved.SavedMessagesRepository] for Saved messages. Its
 * lines and sending go through [com.yet1other.bit.domain.chat.ChatRepository] with [chat]'s id (ADR-044 §8).
 */
interface LiveAreaRepository {
    /** The Live area's chat; made on first use. */
    suspend fun chat(): ChatId

    /** For the row on Chats. */
    val area: Flow<LiveArea>
}

/** Live text rules shared by the composer (enable Send) and the sender (reject). §5.8: one packet, 500 B UTF-8. */
object LiveText {
    const val MAX_BYTES = 500

    /** The text to send, or null when there is nothing to send or it is too long. */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.encodeToByteArray().size > MAX_BYTES) return null
        return text
    }
}
