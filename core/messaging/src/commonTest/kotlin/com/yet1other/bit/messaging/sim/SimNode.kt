package com.yet1other.bit.messaging.sim

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.db.QueryResult
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.Group_chat
import com.yet1other.bit.database.PeersByIds
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DatabaseGate
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.OwnReactions
import com.yet1other.bit.database.message.model.OwnReactionsResult
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.media.file.DefaultFileStore
import com.yet1other.bit.mesh.AnnounceGate
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.mesh.GroupStamp
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.MeshRouterFactory
import com.yet1other.bit.mesh.PacketSigner
import com.yet1other.bit.mesh.PacketVerifier
import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.messaging.file.FileDownloadsSetting
import com.yet1other.bit.messaging.file.deleteLeft
import com.yet1other.bit.messaging.group.GroupEpochs
import com.yet1other.bit.messaging.group.Groups
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.lastOfPeer
import com.yet1other.bit.messaging.messagesOf
import com.yet1other.bit.messaging.model.DeleteMessagesResult
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.LiveStreamEvent
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.RuntimeMode
import com.yet1other.bit.messaging.model.SendPhotosResult
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.messaging.model.SendVoiceResult
import com.yet1other.bit.messaging.model.SetReactionsResult
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.messaging.reactionsOf
import com.yet1other.bit.messaging.runtime.DefaultMessaging
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.protocol.SessionLayerFactory
import com.yet1other.bit.protocol.SessionManager
import com.yet1other.bit.testing.FakeRadio
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.LinkManagerFactory
import com.yet1other.bit.transport.LinkNonces
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.DefaultGroupKeyStore
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.IdentityKeys
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import kotlin.random.Random
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/**
 * One simulated phone: the real stack (link manager, mesh, Noise sessions, delivery, inbox) over a [FakeRadio], an
 * in-memory SQLite database and an in-memory vault. The first [start] makes the identity, as onboarding does. [kill]
 * drops memory and links; [start] after it is an app restart that keeps the database and the vault, as a process kill
 * does (architecture §10.1).
 */
class SimNode(
    val name: String,
    private val air: SimAir,
    private val test: TestScope,
    seed: Long,
    /** An impostor: LINK_HELLO and the mesh header claim this PeerId instead of the one the keys prove. */
    private val claimedPeerId: PeerId? = null,
    /** Wraps the real link manager of each run, to record calls the runtime makes to it. */
    private val wrapLinks: (LinkManager) -> LinkManager = { it },
    /** Wraps the mesh router of each run, to change what the runtime reads from it. */
    private val wrapRouter: (MeshRouter) -> MeshRouter = { it },
    /** Wraps the radio of each process, to record what the runtime commands. */
    private val wrapRadio: (BleRadio) -> BleRadio = { it },
    /** The peer directory of each run; null = the runtime's own. */
    private val directory: ((MeshRouter, CoroutineScope) -> PeerDirectory)? = null,
    /** What this phone's handshake announces; [PeerCapabilities.NONE] is an M2 build. Read at each [start]. */
    var capabilities: PeerCapabilities = PeerCapabilities.SUPPORTED,
    /** Wraps the peer rows of this phone, to count or hold the writes. */
    wrapPeers: (PeerDao) -> PeerDao = { it },
    /** Wraps the message rows of this phone, to make a write fail. */
    wrapMessages: (MessageDao) -> MessageDao = { it },
    /** Wraps the rows of the groups, to fail after a write that is there. */
    wrapGroups: (GroupDao) -> GroupDao = { it },
    /** The chunks of files go over the links; false: a test moves them with [transfer]. */
    private val movesFiles: Boolean = false,
    /** The microphone and the speaker of this phone; null: a build without calls. */
    private val callAudio: CallAudio? = null,
    /** Whether the app is in front. */
    val onScreen: MutableStateFlow<Boolean> = MutableStateFlow(true),
) {
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    /** The key store: it outlives a [kill]. */
    internal val store = SimSecrets()
    private val driver = (inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver

    /** The disk of this phone; [onDisk] does not feel it. */
    internal val disk = FailingDriver(driver)

    /** The gate of the emergency wipe. [database] is behind it, [onDisk] reads past it. */
    val wipeGate = DatabaseGate()
    private val database = AppDatabase((wipeGate.wrap { DriverResult.Ok(disk) }.create() as DriverResult.Ok).driver)
    private val onDisk = AppDatabase(driver)
    private val daos =
        DatabaseDaos.create(database, AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher))
    private val peers = wrapPeers(daos.peers)
    private val messageRows = wrapMessages(daos.messages)
    private val groupRows = wrapGroups(daos.groups)
    private val random = Random(seed)
    private val bytes = RandomBytes { random.nextBytes(it).also(onDrawn) }

    /** Sees every random array of this phone, not a copy: to look at what became of a key. */
    internal var onDrawn: (ByteArray) -> Unit = {}

    /**
     * The link manager draws from its own source: what the radio draws more or less must not move the seeds of
     * everything above it.
     */
    private val linkRandom = Random(seed xor 0x4C494E4B)
    private val linkBytes = RandomBytes { linkRandom.nextBytes(it) }
    private val clock = MonotonicClock { test.testScheduler.currentTime }

    /** Moves this phone's wall clock, as the user or the network can; negative is back in time. */
    var wallShiftMs = 0L
    private val wall = WallClock { 1_800_000_000_000L + test.testScheduler.currentTime + wallShiftMs }

    /** Changes a packet for this phone after the mesh took it and before the session layer sees it. */
    var tamper: (ReceivedPacket) -> ReceivedPacket = { it }

    /** The files of this phone, encrypted; they outlive a [kill]. */
    internal val files = SimDisk()

    internal val fileStore = DefaultFileStore(files, bytes, wall, dispatcher)

    /** The chunks of files in this run, unless this phone [movesFiles] itself. */
    internal lateinit var transfer: FakeTransfer
        private set

    /** The row of a file here; null when there is none. */
    internal suspend fun file(id: MessageId) = daos.files.file(id.toBytes())

    /** A payload of a build that keeps to no rule; it goes with the next [start]. */
    internal suspend fun queueByHand(to: SimNode, id: MessageId, kind: String, payload: ByteArray) =
        onDisk.outboxQueries.insertEvent(id.toBytes(), to.self.toBytes(), kind, Long.MAX_VALUE, payload)

    /** What the user chose for files that come without a tap (ADR-063). */
    internal suspend fun choose(downloads: FileDownloads) =
        daos.settings.put(FileDownloadsSetting.KEY, FileDownloadsSetting.valueOf(downloads))

    /** Lets go of everything of [kind] that may go, as a clear does, and of its files. */
    internal suspend fun clear(kind: String): Long {
        val storage =
            DatabaseDaos.storage(
                database,
                driver,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        var bytes = 0L
        do {
            val batch = storage.removeBatch(kind).also { bytes += it.bytes }
        } while (batch.items > 0)
        fileStore.deleteLeft(daos.files)
        return bytes
    }

    /** This phone has free space for photos and files. */
    var hasRoom = true

    /** The most bytes at once that this phone has room for. */
    var roomFor = Long.MAX_VALUE

    private val vault = DefaultKeyVault(store)
    private val groupKeys = DefaultGroupKeyStore(store)

    /** The phone refuses its keys, as iOS does before the first unlock: [start] ends in [RuntimeMode.Locked]. */
    var keysRefused = false
    private val guardedVault =
        object : KeyVault by vault {
            override suspend fun identity() = if (keysRefused) KeyVaultResult.Unavailable else vault.identity()
        }
    private var job: Job? = null
    private var identityMade = false
    lateinit var runtime: DefaultMessaging
        private set

    lateinit var radio: FakeRadio
        private set

    val self: PeerId
        get() = runtime.self ?: fail("$name has not started")

    /** [mode]: where the runtime is right after the start. */
    fun start(mode: RuntimeMode = if (keysRefused) RuntimeMode.Locked else RuntimeMode.Foreground) {
        if (!identityMade) {
            identityMade = true
            test.backgroundScope.launch(dispatcher) {
                // Keys from the seed, not vault.createIdentity() (the CSPRNG): the PeerIds decide which duplicate
                // link wins and who initiates, so a seed reproduces a run only with fixed keys. Test code only.
                store.put(IDENTITY_ENTRY, random.nextBytes(2 * KeyPair.KEY_SIZE).toHex())
                check(vault.identity() is KeyVaultResult.Present)
                daos.identities.create(name, avatarSeed = null, nowMs = 0)
            }
            test.runCurrent()
        }
        val nodeJob = Job(test.backgroundScope.coroutineContext[Job])
        job = nodeJob
        val scope = CoroutineScope(test.backgroundScope.coroutineContext + dispatcher + nodeJob)
        radio = air.radio(name)
        val radioNow = wrapRadio(radio)
        runtime =
            DefaultMessaging(
                vault = guardedVault,
                identities = daos.identities,
                chats = daos.chats,
                peers = peers,
                messages = messageRows,
                files = daos.files,
                blockRows = daos.blocks,
                verifiedRows = daos.verified,
                events = daos.events,
                settings = daos.settings,
                groupRows = groupRows,
                groupKeys = groupKeys,
                linkManagers = LinkManagerFactory { self, s -> linksOf(radioNow, self, s).also { links = it } },
                routers = SimRouters(),
                sessions = SimSessions(),
                clock = clock,
                wall = wall,
                random = bytes,
                scope = scope,
                ownerDispatcher = { dispatcher },
                directories = directory,
                hasRoom = { hasRoom && it <= roomFor },
                fileStore = fileStore,
                transfers = if (movesFiles) null else { progress -> FakeTransfer(progress).also { transfer = it } },
                callAudio = callAudio,
                onScreen = onScreen,
            )
        live.clear()
        val events = runtime.live.events
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect {
                onLive(it)
                live += it
            }
        }
        runtime.start()
        test.runCurrent()
        check(runtime.mode.value == mode) { "$name: ${runtime.mode.value}" }
    }

    private fun linksOf(radio: BleRadio, self: PeerId, scope: CoroutineScope): LinkManager =
        wrapLinks(DefaultLinkManager(claimedPeerId ?: self, radio, scope, clock, linkBytes))

    /** The link manager of this run, wrapped. */
    lateinit var links: LinkManager
        private set

    /** What the runtime gave the router to decide on announces and known peers. */
    lateinit var gate: AnnounceGate
        private set

    /** The session layer of the latest run. */
    lateinit var sessions: SessionManager
        private set

    private inner class SimSessions : SessionLayerFactory {
        override fun create(identity: IdentityKeys, mesh: MeshRouter, scope: CoroutineScope) =
            fail("the runtime has a directory")

        override fun create(
            identity: IdentityKeys,
            mesh: MeshRouter,
            scope: CoroutineScope,
            directory: PeerDirectory,
            known: (PeerId) -> Boolean,
            nonces: (LinkId) -> LinkNonces?,
            own: PeerCapabilities,
        ) =
            SessionManager(
                    identity,
                    mesh,
                    scope,
                    clock,
                    ownCapabilities =
                        PeerCapabilities(capabilities.features or (own.features and PeerCapabilities.CALLS)),
                    known = known,
                    directory = directory,
                    random = bytes,
                    nonces = nonces,
                )
                .also { sessions = it }
    }

    private inner class SimRouters : MeshRouterFactory {
        override fun create(self: PeerId, links: LinkManager, scope: CoroutineScope): MeshRouter =
            fail("the runtime signs")

        override fun createSigned(
            signer: PacketSigner,
            verifier: PacketVerifier,
            gate: AnnounceGate,
            links: LinkManager,
            scope: CoroutineScope,
        ): MeshRouter {
            this@SimNode.gate = gate
            val self = claimedPeerId ?: signer.self
            val router =
                DefaultMeshRouter(
                    self,
                    links,
                    scope,
                    clock,
                    wall,
                    bytes,
                    signer =
                        object : PacketSigner by signer {
                            override val self = self
                        },
                    // An impostor announces its own keys under the claimed PeerId: its own router must let it.
                    verifier =
                        if (claimedPeerId == null) verifier
                        else
                            object : PacketVerifier by verifier {
                                override fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray) =
                                    verifier.peerIdOf(noiseStaticKey, signingKey).let {
                                        if (it == signer.self) claimedPeerId else it
                                    }
                            },
                    gate = gate,
                )
            mesh = router
            return wrapRouter(
                object : MeshRouter by router {
                    override val received = router.received.map { tamper(it) }

                    override fun broadcastGroup(payload: (GroupStamp) -> GroupMessage) =
                        router.broadcastGroup { stamp ->
                            payload(stamp).also { groupSaid += stamp to it }
                        }

                    override fun sendDirected(
                        to: PeerId,
                        type: PacketType,
                        payload: ByteArray,
                        padded: Boolean,
                        via: LinkId?,
                    ) = router.sendDirected(to, type, payload, padded, via)
                },
            )
        }
    }

    /** The app's collector of the Live stream: it may be slow or hang. */
    var onLive: suspend (LiveStreamEvent) -> Unit = {}

    /** Events of the Live stream since the last [start], in order. */
    val live = mutableListOf<LiveStreamEvent>()

    fun liveTexts(): List<String> = live.filterIsInstance<LiveStreamEvent.Message>().map { it.text }

    suspend fun sendLive(text: String): Boolean = runtime.live.broadcast(bytes.next(16), text)

    suspend fun rename(nickname: String) = daos.identities.setNickname(nickname)

    suspend fun chooseAvatar(seed: Int) = check(daos.identities.setAvatarSeed(seed))

    /** The coroutines of this process, jobs without a body included. */
    fun coroutines(): Int {
        fun count(job: Job): Int = job.children.sumOf { 1 + count(it) }
        return count(job!!)
    }

    /** The process dies: memory, timers and links are gone; the database and the vault stay. */
    fun kill() {
        job?.cancel()
        air.crash(name)
    }

    suspend fun chatWith(other: SimNode): Long = daos.chats.ensurePrivateChat(other.self.toBytes(), 0)

    /** What the app does for "Message privately". */
    suspend fun openChat(other: PeerId): Long = daos.chats.openPrivateChat(other.toBytes(), wall.nowEpochMs())

    /** The row of [other], read past the [wipeGate]; null when there is none. */
    suspend fun row(other: PeerId): PeersByIds? =
        onDisk.peerQueries.peersByIds(listOf(other.toBytes())).awaitAsList().singleOrNull()

    suspend fun rowCount(): Int = onDisk.peerQueries.peerIds().awaitAsList().size

    suspend fun send(chat: Long, text: String, replyTo: MessageId? = null): MessageId {
        val result = runtime.sendText(chat, text, replyTo)
        check(result is SendTextResult.Committed)
        return result.id
    }

    suspend fun sendVoice(chat: Long, frames: ByteArray, durationMs: Long = 60_000L): MessageId {
        val result = runtime.sendVoice(chat, VoiceNote(frames, durationMs, List(32) { it * 8 }))
        check(result is SendVoiceResult.Committed) { "$name: $result" }
        return result.id
    }

    suspend fun sendPhotos(
        chat: Long,
        photos: List<Photo>,
        caption: String = "",
        replyTo: MessageId? = null,
    ): List<MessageId> {
        val result = runtime.sendPhotos(chat, photos, caption, replyTo)
        check(result is SendPhotosResult.Committed) { "$name: $result" }
        return result.ids
    }

    /** The photo's row here as "width x height blurhash album index/count", null when there is none. */
    suspend fun photo(id: MessageId): String? =
        onDisk.mediaQueries.photoOf(id.toBytes()).awaitAsOneOrNull()?.let {
            "${it.width}x${it.height} ${it.blurhash}" +
                if (it.album_id == null) "" else " ${it.album_id} ${it.album_index}/${it.album_count}"
        }

    suspend fun status(id: MessageId): String =
        onDisk.messageQueries.allMessages().awaitAsList().single { it.message_id.contentEquals(id.toBytes()) }.status

    suspend fun sendAgain(chat: Long, id: MessageId): Boolean = runtime.sendAgain(chat, id) == SendAgainResult.Queued

    /** The voice note's state here (RECEIVING, COMPLETE, BROKEN), and its content once whole. */
    suspend fun mediaState(id: MessageId): String? = daos.messages.media(id.toBytes())?.state

    suspend fun mediaContent(id: MessageId): ByteArray? = daos.messages.mediaContent(id.toBytes())

    /** What the app does when the chat is on screen. */
    suspend fun look(chat: Long) {
        daos.lastOfPeer(chat)?.let { runtime.markReadUpTo(chat, MessageId.of(it)) }
    }

    suspend fun unread(chat: Long): Long = daos.chats.chatSummaries().first().single { it.chat_id == chat }.unread

    /** The parts of the voice note stored here. */
    suspend fun mediaParts(id: MessageId): Long = database.mediaQueries.partCount(id.toBytes()).awaitAsOne()

    suspend fun react(target: MessageId, vararg emoji: String) {
        val result = runtime.setReactions(target, emoji.toList())
        check(result is SetReactionsResult.Committed) { "$name: $result" }
    }

    /**
     * An event the peer opens (hop ack) but cannot read (no DELIVERY_ACK), queued in the database only: it goes out
     * after the next [start].
     */
    suspend fun storeUnreadableEvent(target: MessageId, n: Int) =
        storeEvent(target) { _, _ -> byteArrayOf(InnerPayload.REACTIONS.toByte(), n.toByte()) }

    /** A reaction set with any strings, as a newer build would send; it goes out after the next [start]. */
    suspend fun storeReactions(target: MessageId, vararg emoji: String) =
        storeEvent(target) { event, version ->
            val list =
                emoji
                    .map { it.encodeToByteArray() }
                    .fold(byteArrayOf(emoji.size.toByte())) { all, e -> all + e.size.toByte() + e }
            byteArrayOf(InnerPayload.REACTIONS.toByte()) +
                Tlv.Writer()
                    .put(0x81, event)
                    .put(0x82, target.toBytes())
                    .put(0x83, ByteArray(8) { (version shr (56 - 8 * it)).toByte() })
                    .put(0x84, list)
                    .toByteArray()
        }

    private suspend fun storeEvent(target: MessageId, encode: (event: ByteArray, version: Long) -> ByteArray) {
        val set = OwnReactions(bytes.next(16), target.toBytes(), listOf("👍"), wall.nowEpochMs(), Long.MAX_VALUE)
        val result =
            daos.messages.setOwnReactions(
                set,
                nextVersion = { last -> maxOf(set.nowMs, (last ?: 0) + 1) },
            ) { version ->
                encode(set.eventId, version)
            }
        check(result is OwnReactionsResult.Committed)
    }

    suspend fun delete(vararg ids: MessageId, forEveryone: Boolean = true) {
        val result = runtime.deleteMessages(ids.toList(), forEveryone)
        check(result is DeleteMessagesResult.Committed) { "$name: $result" }
    }

    suspend fun edit(chat: Long, id: MessageId, text: String) {
        val result = runtime.editText(chat, id, text)
        check(result == EditTextResult.Done) { "$name: $result" }
    }

    /**
     * The messages of [chat] in display order: the text, with a trailing "*" when it is shown as edited, "?" while the
     * edit is not acked.
     */
    suspend fun texts(chat: Long): List<String> =
        onDisk.messageQueries
            .allMessages()
            .awaitAsList()
            .filter { it.chat_id == chat }
            .map { row ->
                val details = onDisk.messageQueries.messageDetails(row.message_id, chat).awaitAsOne()
                row.body + (if (details.edited_at != null) "*" else "") + if (details.edit_waiting) "?" else ""
            }

    suspend fun typing(chat: Long, typing: Boolean) = runtime.setTyping(chat, typing)

    /** The lines of calls with anybody here, the oldest first, as "kind outcome seconds". */
    suspend fun callLines(): List<String> =
        daos.chats
            .chatSummaries()
            .first()
            .flatMap { daos.events.between(it.chat_id, 0, Long.MAX_VALUE) }
            .sortedBy { it.at }
            .map { "${it.kind} ${it.outcome} ${it.seconds}" }

    /** The reactions in [chat] as "who:emoji" ("me" for this phone), with a trailing "?" while unacked. */
    suspend fun reactions(chat: Long): List<String> =
        daos.reactionsOf(chat).map { (if (it.mine) "me" else "peer") + ":" + it.emoji + if (it.pending) "?" else "" }

    /** How many rows Chats and People have. */
    suspend fun listed(): Pair<Int, Int> = daos.chats.chatSummaries().first().size to daos.peers.people().first().size

    /** The messages of [chat] as the chat screen reads them. */
    suspend fun chatRows(chat: Long) = daos.messagesOf(chat)

    /** Bodies of the messages this phone received, in display order. */
    suspend fun received(): List<String> =
        database.messageQueries.allMessages().awaitAsList().filter { it.status == "RECEIVED" }.map { it.body }

    /** `pending_ack` rows for [other]: acks owed and not yet hop-acked (ADR-028). */
    suspend fun owedRead(other: SimNode): ByteArray? = daos.messages.owedReadMark(other.self.toBytes())

    suspend fun owedAcks(other: SimNode): Int = daos.messages.pendingAcks(other.self.toBytes()).size

    /** Own messages by body → status. */
    suspend fun sentStatus(): Map<String, String> =
        database.messageQueries
            .allMessages()
            .awaitAsList()
            .filter { it.status != "RECEIVED" }
            .associate { it.body to it.status }

    suspend fun sentAt(chat: Long, id: MessageId): Long? = daos.messages.details(chat, id.toBytes())?.sent_at

    suspend fun deliveredAt(chat: Long, id: MessageId): Long? = daos.messages.details(chat, id.toBytes())?.delivered_at

    /** As [sentStatus], past a sealed [wipeGate]. */
    suspend fun statusOnDisk(text: String): String? =
        onDisk.messageQueries.allMessages().awaitAsList().find { it.body == text }?.status

    // --- groups ---

    /** Every group packet of this phone, repeats included. */
    internal val groupSaid = ArrayList<Pair<GroupStamp, GroupMessage>>()

    /** The router of this run, past [wrapRouter]. */
    internal lateinit var mesh: MeshRouter
        private set

    /**
     * The groups as the engine of this phone reads them at a start: to look inside, or to say what the engine never
     * would.
     */
    internal suspend fun epochs() = epochsOver(groupKeys).also { it.load() }

    internal fun epochsOver(keys: GroupKeyStore) = GroupEpochs(daos.groups, keys, vault)

    internal val storedGroupKeys: GroupKeyStore
        get() = groupKeys

    /** The same as the engine holds them. */
    internal suspend fun engineEpochs() = (runtime.groups as Groups).open()

    internal fun sql(statement: String) = driver.execute(null, statement, 0).value

    internal val groups
        get() = daos.groups

    /** Who can be invited: their app said in a session, once, that it knows groups. */
    suspend fun invitable(): Set<PeerId> =
        daos.groups
            .candidates()
            .first()
            .filter {
                it.capabilities?.let { bits -> PeerCapabilities(bits.toInt()).has(PeerCapabilities.GROUPS) } == true
            }
            .mapTo(HashSet()) { PeerId.of(it.peer_id) }

    suspend fun createGroup(name: String, vararg members: SimNode): Long {
        val result = runtime.groups.create(name, members.mapTo(HashSet()) { it.self })
        check(result is CreateGroupResult.Created) { "$name: $result" }
        return result.chat.value
    }

    /** This phone's only group; null while there is none. */
    suspend fun group(): Group_chat? = onDisk.groupQueries.allGroups().awaitAsList().singleOrNull()

    suspend fun join() = check(runtime.groups.join(checkNotNull(group()).chat_id))

    suspend fun say(text: String, chat: Long? = null) {
        val result = runtime.groups.sendText(chat ?: checkNotNull(group()).chat_id, text, null)
        check(result == SendResult.Committed) { "$name: $result" }
    }

    /** Deletes the group's messages with these texts, for this phone. */
    suspend fun unsay(vararg texts: String): Int {
        val chat = checkNotNull(group()).chat_id
        val ids =
            onDisk.groupQueries
                .groupTextsAfter(chat, Long.MIN_VALUE, 0, ByteArray(0), 100_000)
                .awaitAsList()
                .filter { it.body in texts }
                .map { MessageId.of(it.message_id) }
        return runtime.groups.delete(chat, ids)
    }

    /** The kinds of the events in the Outbox that are still to be sent. */
    internal fun waitingEvents(): List<String> =
        driver
            .executeQuery(
                null,
                "SELECT kind FROM outbox WHERE payload IS NOT NULL AND state IN ('PENDING', 'IN_FLIGHT')",
                { rows -> QueryResult.Value(buildList { while (rows.next().value) add(rows.getString(0)!!) }) },
                0,
            )
            .value

    /** The texts of the group as the chat shows them, in order. */
    suspend fun groupTexts(): List<String> =
        onDisk.groupQueries
            .groupTextsAfter(
                chat_id = group()?.chat_id ?: return emptyList(),
                sort_key = Long.MIN_VALUE,
                counter = 0,
                message_id = ByteArray(0),
                count = 100_000,
            )
            .awaitAsList()
            .map { it.body }

    /** The kinds of all messages of the group, lines too. */
    internal suspend fun groupLines(): List<String> =
        onDisk.groupQueries
            .groupMessagesBetween(
                chat_id = checkNotNull(group()).chat_id,
                from_key = Long.MIN_VALUE,
                from_counter = 0,
                from_id = ByteArray(0),
                to_key = Long.MAX_VALUE,
                to_counter = 0,
                to_id = ByteArray(0),
            )
            .awaitAsList()
            .map { it.kind }

    /** "delivered/members" of the own text; null when it is not here. */
    suspend fun receipt(text: String): String? {
        val chat = group()?.chat_id ?: return null
        val id =
            onDisk.groupQueries
                .groupTextsAfter(chat, Long.MIN_VALUE, 0, ByteArray(0), 100_000)
                .awaitAsList()
                .singleOrNull { it.body == text }
                ?.message_id ?: return null
        return daos.groups.receipts(chat, id).let { all -> "${all.count { it.delivered }}/${all.size}" }
    }

    fun now(): Long = wall.nowEpochMs()

    private companion object {
        /** The vault entry of `DefaultKeyVault` (private there): Noise private key ‖ Ed25519 seed, hex. */
        const val IDENTITY_ENTRY = "identity.keys.v2"
    }
}

/** Advances virtual time in steps until [done] holds; fails with [what] after [maxMs]. */
suspend fun TestScope.awaitUntil(
    what: String,
    maxMs: Long = 30 * 60_000L,
    stepMs: Long = 500,
    done: suspend () -> Boolean,
) {
    var waited = 0L
    while (!done()) {
        if (waited >= maxMs) fail("timed out after ${maxMs / 1000} s (virtual): $what")
        advanceTimeBy(stepMs)
        runCurrent()
        waited += stepMs
    }
}

/** A phone of a build that has the screens of groups: [PeerCapabilities.SUPPORTED] says so only with them. */
internal fun groupNode(
    name: String,
    air: SimAir,
    test: TestScope,
    seed: Long,
    wrapRouter: (MeshRouter) -> MeshRouter = { it },
    wrapGroups: (GroupDao) -> GroupDao = { it },
    callAudio: CallAudio? = null,
) =
    SimNode(
        name,
        air,
        test,
        seed,
        wrapRouter = wrapRouter,
        wrapGroups = wrapGroups,
        callAudio = callAudio,
        capabilities = PeerCapabilities(PeerCapabilities.SUPPORTED.features or PeerCapabilities.GROUPS),
    )
