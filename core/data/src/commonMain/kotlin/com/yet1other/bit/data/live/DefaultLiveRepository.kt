package com.yet1other.bit.data.live

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.text.DisplayText
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.database.LiveEntries
import com.yet1other.bit.database.live.LiveDao
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.domain.chat.ChatEntry
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.domain.live.LiveAuthor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.domain.live.LiveText
import com.yet1other.bit.domain.live.PeerKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Instant

/**
 * The Live area (C5, ADR-011) over the `live_message` rows and a [LiveSource]. Once [start]ed (with the
 * mesh runtime) it records what the source receives, adds "You left the area" when the in-area count falls to 0,
 * and applies [LiveRetention]. It records from the source's one ordered event stream, one event at a time, so a clear on
 * entering an area never removes a message of the new area.
 *
 * Read and written as a chat through [LiveChat]. [LiveRepository] is the old way in, over the same rows and the same send,
 * until `feature:live` goes (ADR-044 §8).
 */
@SingleIn(AppScope::class)
@Inject
internal class DefaultLiveRepository(
    private val live: LiveDao,
    private val source: LiveSource,
    private val retention: LiveRetention,
    private val wall: WallClock,
    private val random: RandomBytes,
    private val dispatchers: AppDispatchers,
) : LiveRepository, LiveAreaRepository, LiveChat, LiveRecording {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val started = MutableStateFlow(false)

    /** The in-area count from the last [LiveEvent.AreaChanged] recorded: what Send and the screen go by. */
    private val inAreaNow = MutableStateFlow(0)

    override val area: Flow<LiveArea> = inAreaNow.map(::LiveArea)

    override suspend fun chat(): ChatId = ChatId(live.ensureChat(wall.nowEpochMs()))

    override suspend fun isLive(chat: ChatId): Boolean = live.isLiveChat(chat.value)

    override fun header(chat: ChatId): Flow<ChatHeader> =
        inAreaNow.map { ChatHeader(chat, ChatKind.Live, nearby = it > 0, inArea = it) }

    /** Recording state, touched under [lock] by the event collector and the once-a-minute mark. */
    private val lock = Mutex()
    private var inArea = 0
    private var markedAt = Long.MIN_VALUE

    override fun start() {
        if (!started.compareAndSet(expect = false, update = true)) return
        // Undispatched: the collector is subscribed to the source's events before start() returns.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.events.collect { event -> lock.withLock { record(event) } }
        }
        scope.launch {
            while (true) {
                retention.sweep(wall.nowEpochMs())
                delay(LiveRetention.SWEEP_EVERY_MS)
            }
        }
        // The "still in the area" mark: its own loop, so it never reorders the source's events.
        scope.launch {
            while (true) {
                delay(LiveRetention.IN_AREA_MARK_EVERY_MS)
                lock.withLock { if (inArea > 0) markInArea(wall.nowEpochMs(), force = false) }
            }
        }
    }

    /**
     * The history without rows older than [LiveRetention.KEEP_MS]: the sweep deletes them only every few hours, so
     * "1 day" is exact here. While collected, the list is emitted again when its oldest row reaches the limit.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> history(map: (List<LiveEntries>) -> List<T>): Flow<List<T>> = live.entries().transformLatest { rows ->
        while (true) {
            val cut = wall.nowEpochMs() - LiveRetention.KEEP_MS
            val kept = rows.filter { it.sort_key >= cut }
            emit(map(kept))
            val oldest = kept.minOfOrNull { it.sort_key } ?: break
            delay(oldest - cut + 1)
        }
        // The rows come again after every write to a peer or a chat, and a store collects on the main thread.
    }.distinctUntilChanged().flowOn(dispatchers.default)

    override fun lines(): Flow<List<ChatEntry>> = history { it.toChatEntries() }

    override fun entries(): Flow<List<LiveEntry>> = history { rows -> rows.mapNotNull { it.toDomain() } }

    override suspend fun messageDetails(key: MessageKey): MessageDetails? = idOf(key.value)?.let { live.details(it) }?.toDomain()

    override suspend fun send(text: String, replyTo: MessageKey?): LiveSendResult = when (sendText(text, replyTo)) {
        SendResult.Committed -> LiveSendResult.Sent
        SendResult.Invalid -> LiveSendResult.Invalid
        SendResult.OutOfArea, SendResult.NoSuchChat, SendResult.NotAllowed -> LiveSendResult.OutOfArea
    }

    override suspend fun sendText(text: String, replyTo: MessageKey?): SendResult {
        val body = LiveText.normalize(text) ?: return SendResult.Invalid
        if (inAreaNow.value == 0) return SendResult.OutOfArea
        val id = random.next(MESSAGE_ID_SIZE)
        val reply = replyTo?.let { idOf(it.value) }?.takeIf { live.details(it) != null }
        val now = wall.nowEpochMs()
        // Not cancelled between the two (the screen may close): what was broadcast is always in the history.
        return withContext(NonCancellable) {
            // False also while the area still counts a peer whose link was just lost: nothing is kept, the caller is told.
            if (!source.broadcast(LiveOutgoing(id, body, reply))) return@withContext SendResult.OutOfArea
            val own = NewLiveEntry(id, null, null, LiveKind.TEXT, body, reply, atMs = now, receivedAtMs = null)
            live.insert(own, seenAtMs = now)
            SendResult.Committed
        }
    }

    /** For tests: stops recording. The app keeps the repository for its whole life. */
    fun close() = scope.cancel()

    private suspend fun record(event: LiveEvent) {
        when (event) {
            is LiveEvent.AreaChanged -> {
                val before = inArea
                inArea = event.inArea
                inAreaNow.value = inArea
                val now = wall.nowEpochMs()
                if (before == 0 && inArea > 0) {
                    retention.onAreaEntered(now)
                    markInArea(now, force = true)
                }
                if (before > 0 && inArea == 0) {
                    retention.markLeft(now)
                    insertSystem(LiveKind.LEFT, sender = null)
                }
            }
            is LiveEvent.Received -> receive(event)
        }
    }

    private suspend fun markInArea(now: Long, force: Boolean) {
        if (!force && now - markedAt < LiveRetention.IN_AREA_MARK_EVERY_MS) return
        retention.markInArea(now)
        markedAt = now
    }

    private suspend fun receive(packet: LiveEvent.Received) {
        if (packet.sender.fingerprint.size != FINGERPRINT_SIZE) return
        when (packet) {
            is LiveEvent.Message -> {
                if (packet.messageId.size != MESSAGE_ID_SIZE || LiveText.normalize(packet.text) == null) return
                val text = DisplayText.message(packet.text) ?: return
                val now = wall.nowEpochMs()
                live.insert(
                    NewLiveEntry(
                        messageId = packet.messageId,
                        sender = packet.sender.fingerprint,
                        senderName = Nickname.shown(packet.sender.nickname),
                        kind = LiveKind.TEXT,
                        body = text,
                        replyTo = packet.replyTo?.takeIf { it.size == MESSAGE_ID_SIZE },
                        // §6.3: min(sent_at, received_at); a clock ahead of ours does not push it to the bottom.
                        atMs = minOf(packet.sentAtMs, now),
                        receivedAtMs = now,
                        avatarSeed = packet.sender.avatarSeed,
                        sentAtMs = packet.sentAtMs,
                    ),
                    seenAtMs = now,
                )
            }
            is LiveEvent.Joined -> insertSystem(LiveKind.JOINED, packet.sender)
        }
    }

    private suspend fun insertSystem(body: String, sender: LiveSender?) {
        val now = wall.nowEpochMs()
        live.insert(
            NewLiveEntry(
                messageId = random.next(MESSAGE_ID_SIZE),
                sender = sender?.fingerprint,
                senderName = sender?.nickname?.let(Nickname::shown),
                kind = LiveKind.SYSTEM,
                body = body,
                replyTo = null,
                atMs = now,
                receivedAtMs = now,
                avatarSeed = sender?.avatarSeed,
            ),
            seenAtMs = now,
        )
    }

    private companion object {
        const val MESSAGE_ID_SIZE = 16
        const val FINGERPRINT_SIZE = 16

        /** A [MessageKey] of a Live row back to its 16-byte id; null for anything else. */
        fun idOf(key: String): ByteArray? =
            runCatching { key.hexToBytes() }.getOrNull()?.takeIf { it.size == MESSAGE_ID_SIZE }
    }
}

internal fun LiveEntries.toDomain(): LiveEntry? {
    val key = MessageKey(message_id.toHex())
    val at = Instant.fromEpochMilliseconds(sort_key)
    val author = sender?.let { authorOf(it, sender_name) }
    return when (kind) {
        LiveKind.TEXT -> LiveEntry.Message(key, at, author, body, reply_to?.let { MessageKey(it.toHex()) })
        LiveKind.SYSTEM -> when (body) {
            LiveKind.JOINED -> author?.let { LiveEntry.Joined(key, at, it) }
            LiveKind.LEFT -> LiveEntry.YouLeft(key, at)
            else -> null
        }
        else -> null
    }
}

/**
 * PeerKey = the fingerprint in hex; colour = fingerprint[0] mod 8 (C1); suffix = its first 4 hex digits, upper case, also
 * the name of an author without one.
 */
private fun authorOf(fingerprint: ByteArray, nickname: String?): LiveAuthor {
    val hex = fingerprint.toHex()
    val suffix = hex.take(4).uppercase()
    return LiveAuthor(
        peer = PeerKey(hex),
        nickname = nickname ?: suffix,
        colorIndex = (fingerprint[0].toInt() and 0xFF) % 8,
        fingerprintSuffix = suffix,
    )
}
