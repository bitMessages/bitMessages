# 2. Interfaces (sketches)

Signatures only. Names and shapes may change in implementation; the boundaries and the rules in the comments
may not without an ADR. All types crossing a boundary are immutable. No function at a boundary throws for an
expected failure: it returns a sealed result ([09-errors-observability.md](09-errors-observability.md)).

## 2.0 The state-owner pattern (every engine below)

```kotlin
// :core:common — one pattern for LinkManager, MeshRouter, SessionManager, DeliveryEngine, FileTransfer, WipeService.
/** Pure and deterministic: no I/O, no clock reads, no randomness. Time and random bytes come in as events. */
fun interface Reducer<S, E, X> {
    fun reduce(state: S, event: E): Next<S, X>
}
data class Next<S, X>(val state: S, val effects: List<X> = emptyList())

/** The only place a module's state changes. One coroutine, one inbox, state published as snapshots. */
interface StateOwner<S, E> {
    val state: StateFlow<S>
    /** Never suspends, never blocks the caller. Returns false if the inbox is full (counted, see §9). */
    fun offer(event: E): Boolean
}

/** Time is an input. Tests use a virtual clock. */
interface MonotonicClock { fun nowMs(): Long }          // timers, backoff, timeouts
interface WallClock { fun nowEpochMs(): Long }         // only for timestamps shown to people and on the wire
```

## 2.1 Transport (`:core:transport`)

```kotlin
@JvmInline value class LinkId(val value: Long)          // local, per process, never on the wire
enum class LinkRole { Central, Peripheral }
enum class Bearer { Gatt, L2cap, WifiAware, Hotspot }

/** Platform BLE adapter (Blue Falcon on Android and Apple). Raw events in, raw commands out. No policy. */
interface BleRadio {
    val events: Flow<RadioEvent>                       // Discovered, Connected, Disconnected, MtuChanged,
                                                       // WriteReady, FrameReceived, L2capOpened, AdapterState…
    fun startScan(profile: ScanProfile)                // UUID filter always set (iOS background, Android screen off)
    fun stopScan()
    fun startAdvertising(profile: AdvertiseProfile)
    fun stopAdvertising()
    fun connect(device: RadioDeviceRef)
    fun disconnect(device: RadioDeviceRef)
    /** One ATT-sized write. Caller waits for WriteReady before the next (see §8 backpressure). */
    fun write(device: RadioDeviceRef, role: LinkRole, segment: ByteArray): WriteAccepted
    fun openL2cap(device: RadioDeviceRef, psm: Int)    // M7
    fun publishL2cap(): Int?                           // M7: BlueFalconPeripheral.publishL2capChannel (PR #330, ADR-003)
}

/** Owns every link. Discovery, role choice, duplicate detection, reconnect, teardown. */
interface LinkManager : StateOwner<LinkManagerState, LinkEvent> {
    /** Ready links only. Each Link has its own bounded queues; a slow link never blocks another. */
    val links: StateFlow<Map<LinkId, LinkInfo>>
    val inbound: Flow<InboundFrame>                    // (linkId, channel, bytes)
    fun send(linkId: LinkId, channel: Channel, frame: ByteArray, cls: TrafficClass): SendResult
    fun setPowerProfile(profile: PowerProfile)         // §8 battery: scan/advertise duty cycle, link budget
}

data class LinkInfo(
    val id: LinkId, val role: LinkRole, val bearer: Bearer,
    val neighborHint: PeerId?,                         // from LINK_HELLO, unauthenticated until bound (ADR-013)
    val boundPeer: PeerId?,                            // authenticated by LINK_BIND inside Noise
    val mtu: Int, val queuedBytes: Int,
)

enum class Channel { Control, Mesh, Bulk }              // Multiplexer priorities, highest first
enum class TrafficClass { Control, Directed, Broadcast, Relay, Bulk }

sealed interface SendResult {
    data object Queued : SendResult
    data object QueueFull : SendResult                 // caller decides: drop (relay) or keep in Outbox (own)
    data object LinkGone : SendResult
}

/** Priority scheduling of channels over one bearer. Control > Mesh > Bulk, with Bulk weight 1 of 5. */
interface Multiplexer {
    fun enqueue(channel: Channel, frame: ByteArray): SendResult
    /** Called when the bearer can take more bytes. Returns null when nothing is due (pacing). */
    fun nextSegment(maxBytes: Int, nowMs: Long): ByteArray?
    fun onBulkCredit(bytes: Int)                       // receiver-granted credit (ADR-022)
}

/** Fast transfer bearer: Wi-Fi Aware or local hotspot. Opened per transfer, closed after. */
interface LocalLinkTransport {
    val availability: StateFlow<FastTransferAvailability>   // Off, Unsupported, Available, NeedsPairing
    suspend fun open(peer: PeerId, secret: FastTransferSecret, timeoutMs: Long): LocalLinkResult
}
interface LocalLink : AutoCloseable {
    val input: Source; val output: Sink                // kotlinx-io
    val bearer: Bearer
}
```

## 2.2 Mesh (`:core:mesh`)

```kotlin
@JvmInline value class PeerId(val bytes: ByteArray)     // 8 bytes, first bytes of the fingerprint
@JvmInline value class PacketId(val bytes: ByteArray)   // 8 random bytes per transmission attempt

/** Packet codec, dedup, TTL, relay, fragments, announces. Knows nothing about Noise or the database. */
interface MeshRouter : StateOwner<MeshState, MeshEvent> {
    val received: Flow<ReceivedPacket>                 // after dedup, signature check and reassembly
    /** Directed: neighbor shortcut if the peer is 1 hop away, else flood with TTL (ADR-020). */
    fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, opts: SendOptions): MeshSendResult
    fun broadcast(type: PacketType, payload: ByteArray, opts: SendOptions): MeshSendResult
}

data class ReceivedPacket(
    val type: PacketType, val sender: PeerId, val packetId: PacketId,
    val hops: Int,                                     // 0 = came straight from the sender (nearby)
    val ingress: LinkId, val payload: ByteArray, val sentAtEpochMs: Long,
)
data class SendOptions(val initialTtl: Int = 7, val signed: Boolean, val pad: PadPolicy = PadPolicy.None)
sealed interface MeshSendResult { data object Sent : MeshSendResult; data object NoRoute : MeshSendResult;
                                  data object Backpressure : MeshSendResult }

/** Who is reachable and how far. Fed by announces and link events. */
interface PeerDirectory {
    val reachability: StateFlow<Map<PeerId, Reachability>>   // Nearby, ViaHops(n), OutOfRange(lastSeen)
    val area: StateFlow<AreaSummary>                         // inArea, nearby (1 hop), viaHops
}

/** Hands mesh the local identity for announces without exposing private keys. */
interface PacketSigner { val self: PeerId; fun sign(bytes: ByteArray): ByteArray }
```

## 2.3 Crypto and identity (`:core:crypto`, `:core:vault`)

```kotlin
/** Noise_XX_25519_ChaChaPoly_SHA256, one handshake. Pure state machine; random bytes passed in. */
class NoiseXxHandshake(role: NoiseRole, local: StaticKeyPair, prologue: ByteArray) {
    fun writeMessage(payload: ByteArray, ephemeral: KeyPair? = null): HandshakeStep
    fun readMessage(message: ByteArray): HandshakeStep
}
sealed interface HandshakeStep {
    data class Continue(val out: ByteArray?) : HandshakeStep
    data class Done(val out: ByteArray?, val remoteStatic: PublicKey, val transport: TransportKeys,
                    val handshakeHash: ByteArray) : HandshakeStep
    data class Failed(val reason: HandshakeFailure) : HandshakeStep
}
/** Explicit 8-byte nonce per message plus a replay window, so mesh loss and reordering are safe. */
interface TransportCipher {
    fun seal(plaintext: ByteArray): ByteArray          // nonce(8) || ciphertext || tag(16)
    fun open(message: ByteArray): OpenResult           // Ok, Replay, Invalid
}

interface KeyVault {
    suspend fun identity(): KeyVaultResult<IdentityKeys>
    suspend fun createIdentity(): KeyVaultResult<IdentityKeys>   // only after identity() == Absent
    suspend fun put(ref: SecretRef, secret: ByteArray): KeyVaultResult<Unit>
    suspend fun get(ref: SecretRef): KeyVaultResult<ByteArray>
    suspend fun delete(ref: SecretRef): KeyVaultResult<Unit>
    /** Deletes every secret and the keys that protect them (KSafe clearAll on the secrets store). */
    suspend fun wipeAll(): KeyVaultResult<Unit>
}
sealed interface KeyVaultResult<out T> {
    data class Present<T>(val value: T) : KeyVaultResult<T>
    data object Absent : KeyVaultResult<Nothing>       // store readable and has no such entry
    data object Unavailable : KeyVaultResult<Nothing>  // device not unlocked since boot: retry later, never recreate
    data class Failed(val cause: VaultError) : KeyVaultResult<Nothing>
}
```

## 2.4 Protocol (`:core:protocol`)

```kotlin
/** One Noise session per peer. Lazy: created on first need, never persisted (ADR-004). */
interface SessionManager : StateOwner<SessionsState, SessionEvent> {
    val sessions: StateFlow<Map<PeerId, SessionStatus>>      // None, Handshaking, Established, Failed
    /** Suspends until established or timeout. Starts a handshake if none is running. */
    suspend fun ensure(peer: PeerId, timeoutMs: Long): SessionResult
    fun seal(peer: PeerId, payload: InnerPayload): SealResult        // InnerPayload = typed TLV (§5.4)
    val opened: Flow<OpenedPayload>                                  // (peer, hops, ingress, payload)
    /** Capabilities, protocol version, favorite flag, avatar hash: only here, never in announces. */
    val peerState: StateFlow<Map<PeerId, PeerState>>
}

interface GroupKeyManager {
    suspend fun create(name: String, members: List<PeerId>): GroupResult      // ≤ 16 members (ADR-024)
    suspend fun rotate(group: GroupId, removed: Set<PeerId>): GroupResult     // new epoch; updates go through Outbox
    fun encrypt(group: GroupId, plaintext: ByteArray): GroupCiphertext        // sender ratchet step, padding 256/512
    fun decrypt(packet: GroupCiphertext): GroupOpenResult                     // current or previous epoch only
}

interface VerificationService {
    val myQr: Flow<QrPayload>                          // new one-time value every 30 s
    suspend fun onScanned(qr: ByteArray): ScanOutcome  // ShowCheckCode(code) | WrongCode | Expired | Unknown
    /** Incoming confirm request: accepted only with hops == 0 on a link bound to the sender (ADR-013). */
    val incomingConfirm: Flow<ConfirmPrompt>           // check code computed locally, never received
    suspend fun answer(prompt: ConfirmPrompt, match: Boolean)
    fun safetyNumber(peer: PeerId): SafetyNumber       // 12 groups of 5 digits
}
```

## 2.5 Messaging (`:core:messaging`)

```kotlin
/** Sender-side store. Every method is one database transaction. */
interface Outbox {
    /** Inserts the message and its Outbox entry atomically. The UI shows it only after this returns. */
    suspend fun enqueue(message: OutgoingMessage, expiresAtMs: Long): MessageId
    fun due(nowMs: Long): Flow<List<OutboxEntry>>
    suspend fun markInFlight(entry: OutboxEntryId, packet: PacketId, nowMs: Long)
    suspend fun onAck(message: MessageId, from: PeerId, kind: AckKind, atMs: Long)   // idempotent
    suspend fun expire(nowMs: Long): Int                                             // → Failed
    suspend fun sendAgain(message: MessageId, toMembers: Set<PeerId>?, expiresAtMs: Long)
    suspend fun cancel(message: MessageId)
}

/** The single owner of delivery state. Reacts to Outbox due times, reachability, sessions and acks. */
interface DeliveryEngine : StateOwner<DeliveryState, DeliveryEvent>

interface FileTransfer : StateOwner<TransfersState, TransferEvent> {
    suspend fun offer(to: Recipient, file: PreparedMedia): TransferId
    suspend fun accept(id: TransferId, choose: Set<Int>? = null)    // album: choose tiles
    suspend fun decline(id: TransferId)
    suspend fun cancel(id: TransferId)
    val progress: StateFlow<Map<TransferId, TransferProgress>>
}

/** Starts and stops the whole stack per app state; the platform services call it. */
interface MeshRuntime {
    val mode: StateFlow<RuntimeMode>   // Stopped, Locked (no protected data), Foreground, Background, Wiping
    fun onAppState(state: AppState)    // foreground, background, protected data available / unavailable
    fun onPowerState(power: PowerState)
}
```

## 2.6 Media (`:core:media`)

```kotlin
interface MediaPipeline {
    /** Decode, resize to the BLE budget, re-encode (drops all metadata), then check with Kim. */
    suspend fun prepare(input: MediaSource, target: MediaTarget): MediaResult   // target: BleCompressed(maxBytes) | Original
}
data class PreparedMedia(val file: FileRef, val bytes: Long, val mime: String, val width: Int,
                         val height: Int, val blurhash: String, val sha256: ByteArray)
sealed interface MediaResult { data class Ok(val media: PreparedMedia) : MediaResult
                               data class MetadataLeft(val tags: List<String>) : MediaResult   // never sent
                               data class Failed(val reason: MediaError) : MediaResult }
object Blurhash { fun encode(pixels: IntArray, w: Int, h: Int, cx: Int = 4, cy: Int = 3): String }  // ~28 B
```

## 2.7 Storage and wipe (`:core:database`, `:core:wipe`)

```kotlin
/** The single place that creates the SQL driver. Changing to SQLCipher changes only implementations of this. */
interface DatabaseDriverFactory {
    fun create(key: DatabaseKey?): DriverResult          // key == null in this phase (ADR-006)
    val files: DatabaseFiles                             // db, -wal, -shm, -journal paths for wipe and migration
}
sealed interface DriverResult { data class Ok(val driver: SqlDriver) : DriverResult
                                data object ProtectedDataUnavailable : DriverResult   // iOS before first unlock
                                data class Failed(val cause: Throwable) : DriverResult }

interface WipeService {
    val state: StateFlow<WipeState>      // Idle, Holding(progress), Erasing(step), Failed(step), Done
    fun holdStarted(); fun holdReleased()               // 3 s hold drives the C11 states
    suspend fun resumeIfMarked()                        // first thing at every launch
}
```

## 2.8 Domain interfaces used by features (`:core:domain`)

```kotlin
interface ChatRepository {
    fun chats(): Flow<List<ChatSummary>>
    fun chat(id: ChatId): Flow<ChatHeader?>                 // kind (ADR-044), nearby, typing; null: not there
    suspend fun privateChat(peer: PeerId): ChatId?          // "Message privately" from the Live area
    suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails?
    suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey? = null): SendResult
    suspend fun sendAgain(chat: ChatId, key: MessageKey): SendResult  // Live: a message nobody took (ADR-046 §7)
    suspend fun editText(chat: ChatId, key: MessageKey, text: String): EditResult  // ADR-048, not implemented
    suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult
    suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean): DeleteMessagesResult
    suspend fun setTyping(chat: ChatId, typing: Boolean)
    suspend fun setPinned(chats: Set<ChatId>, on: Boolean)  // also setArchived, setMuted
}
// The messages: a window around a place, never the whole chat. One ChatHistory per open chat; ChatHistoryRepository opens it and marks what was seen as read.
interface ChatHistory { val window: Flow<HistoryWindow>; suspend fun goTo(place: HistoryPlace): GoTo; fun loadOlder(); fun loadNewer() }
interface ChatDraftRepository { val drafts: Flow<Map<ChatId, ChatDraft>> }  // an unsent text and the place of the list, per chat
sealed interface ChatKind { val capabilities: ChatCapabilities  // what screens and menus ask (ADR-044)
                            data class Private(val peerCode: String); data object Saved; data object Live; data object Group }
suspend fun ChatRepository.forwardText(chat: ChatId, text: String): SendResult  // the only way to forward; refuses Live
interface LiveAreaRepository { suspend fun chat(): ChatId; val area: Flow<LiveArea> }
interface PeerRepository { fun peer(id: PeerId): Flow<Peer>; fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>> }  // ADR-055
// Planned in it: setFavorite and block (M5).
interface PeopleRepository { val people: Flow<List<Person>> }      // C6: peer, private chat, nearby
interface NetworkRepository { fun status(): Flow<NetworkStatus> }  // area counts, Bluetooth state, fast transfer
interface OutboxRepository { val items: Flow<List<OutboxItem>>     // waiting and failed, one query; Cancel is deleteMessages
                             suspend fun sendAgain(chat: ChatId, key: MessageKey): SendAgainResult }  // retry now, or 72 h anew
```
