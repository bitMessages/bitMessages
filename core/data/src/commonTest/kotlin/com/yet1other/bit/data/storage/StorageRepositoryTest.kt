package com.yet1other.bit.data.storage

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.FailingDriver
import com.yet1other.bit.data.NoFiles
import com.yet1other.bit.data.chat.history.DefaultChatHistoryRepository
import com.yet1other.bit.data.chat.history.messagesOf
import com.yet1other.bit.data.live.NoGroups
import com.yet1other.bit.data.live.NoLiveChat
import com.yet1other.bit.data.live.NoMessaging
import com.yet1other.bit.data.saved.DefaultSavedMessagesRepository
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.model.ChatAmount
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.messaging.RelayCount
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

/**
 * "Data and storage" over a real database (ADR-063). Which row may go by its state is in StorageDaoTest; here: by kind,
 * by period, and what a stop in between leaves.
 */
class StorageRepositoryTest {
    private val disk = FailingDriver((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
    private val database = AppDatabase(disk)
    private val dispatchers = AppDispatchers(default = Dispatchers.Unconfined, io = Dispatchers.Unconfined)
    private val daos = DatabaseDaos.create(database, dispatchers)
    private var now = 100.days.inWholeMilliseconds
    private val wall = WallClock { now }

    /** The files on the disk, by name. */
    private val onDisk = mutableSetOf<String>()
    private var killedBeforeDelete = false
    private var killedAfterDelete = false
    private var stuck: String? = null

    /** Set: the disk takes until then to delete. */
    private var hold: CompletableDeferred<Unit>? = null
    private val store: FileStore =
        object : FileStore by NoFiles {
            override suspend fun delete(names: Collection<String>): Set<String> {
                hold?.await()
                if (killedBeforeDelete) throw CancellationException("killed")
                val gone = names.toSet() - setOfNotNull(stuck)
                onDisk -= gone
                if (killedAfterDelete) throw CancellationException("killed")
                return gone
            }
        }
    private val relayed = MutableStateFlow(0L)
    private val relays =
        object : RelayCount {
            override val passedOn: StateFlow<Long> = relayed
        }
    private var free: Long? = 7
    private val retention: ContentRetention =
        ContentRetention(DatabaseDaos.storage(database, disk, dispatchers), daos.files, store, daos.settings)
    private val storage: StorageRepository =
        DefaultStorageRepository(
            DatabaseDaos.storage(database, disk, dispatchers),
            retention,
            daos.settings,
            space { checkNotNull(free) },
            wall,
            relays,
        )
    private val saved =
        DefaultSavedMessagesRepository(daos.saved, daos.settings, wall, RandomBytes { ByteArray(it) { 1 } }, NoFiles)
    private val history =
        DefaultChatHistoryRepository(
            daos.history,
            daos.messages,
            daos.events,
            NoMessaging(),
            FakeSettingsRepository(),
            saved,
            NoLiveChat,
            NoGroups,
            space(),
            dispatchers,
            wall,
        )

    private val peer = ByteArray(8) { 7 }
    private var chat = 0L
    private var next = 0

    private fun id() =
        ByteArray(16).also {
            it[14] = (++next shr 8).toByte()
            it[15] = next.toByte()
        }

    private fun test(block: suspend () -> Unit) = runTest {
        chat = daos.chats.ensurePrivateChat(peer, 1)
        block()
    }

    private fun media(photo: Boolean) =
        if (photo) {
            NewMedia("image/jpeg", 10, parts = 1, sha256 = ByteArray(32), photo = NewPhoto(4, 3, "blur", null))
        } else {
            NewMedia(
                "audio/opus",
                10,
                parts = 1,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 6_000,
                waveform = byteArrayOf(1, 2, 3),
            )
        }

    private suspend fun own(photo: Boolean, at: Long, delivered: Boolean) {
        val (id, part) = id() to id()
        val message = NewOutgoing(id, chat, peer, "", at, at + 100, MessageStatus.SENDING)
        val parts = listOf(NewPart(0, part, ByteArray(10)))
        if (photo)
            daos.messages.insertOutgoingPhotos(listOf(NewOwnPhoto(message, media(true), parts))) { _, _ ->
                ByteArray(1)
            }
        else daos.messages.insertOutgoingMedia(message, media(false), parts, { ByteArray(1) }, { ByteArray(1) })
        if (delivered) listOf(part, id).forEach { daos.messages.markDelivered(it, at) }
    }

    private suspend fun theirs(photo: Boolean, at: Long) {
        val id = id()
        daos.messages.insertIncomingMedia(NewIncoming(id, chat, peer, 1, at, at, "", 1), media(photo)) { at }
        daos.messages.applyPeerPart(
            PeerPart(id(), id, peer, 0, ByteArray(10), at),
            { ByteArray(32) },
            { _, _, _ -> true },
            staleUpToMs = -1,
        )
        read(id, at)
    }

    private suspend fun read(id: ByteArray, at: Long) =
        daos.messages.markReadUpTo(chat, id, tellPeer = false, nowMs = at)

    private fun source(at: Long) = FileEventSource(at, at + 1_000, { id() }) { _, _, _, _ -> ByteArray(1) }

    private fun file(at: Long) =
        NewFile(id(), "a.pdf", 1_000, ByteArray(32), ByteArray(32), 100, 5, expiresAtMs = at + 1_000)

    private fun stored() = "f${++next}".also { onDisk += it }

    private suspend fun ownFile(at: Long) =
        daos.files.offer(
            NewOutgoing(id(), chat, peer, "", at, at + 100, MessageStatus.SENDING),
            file(at),
            StoredAt(stored(), ByteArray(32)),
        ) {
            ByteArray(1)
        }

    private suspend fun theirFile(at: Long) {
        val (id, name) = id() to stored()
        daos.files.offered(NewIncoming(id, chat, peer, 1, 1, at, "", 0), file(at), source(at)) { 1 }
        assertNotNull(daos.files.accept(chat, id, StoredAt(name, ByteArray(32)), room = true, source(at)))
        assertNotNull(daos.files.came(id, 5, name, matches = true, source(at)))
        read(id, at)
    }

    /** At [at]: of each kind one that may go. */
    private suspend fun done(at: Long) {
        for (photo in listOf(true, false)) {
            own(photo, at, delivered = true)
            theirs(photo, at)
        }
        theirFile(at)
    }

    /** At [at]: what waits in the Outbox, and an offer that stands. */
    private suspend fun waiting(at: Long) {
        for (photo in listOf(true, false)) own(photo, at, delivered = false)
        ownFile(at)
    }

    private suspend fun savedOnes() {
        daos.saved.insertVoice(NewSaved(id(), "", 1, null), NewSavedVoice(2, 1_000, byteArrayOf(1), ByteArray(3)))
        daos.saved.insertPhotos(
            listOf(NewSavedPhoto(NewSaved(id(), "", 2, null), NewPhoto(4, 3, "blur", null), ByteArray(4))),
        )
        daos.saved.insertFile(NewSavedFile(NewSaved(id(), "", 3, null), "s.pdf", 5, stored(), ByteArray(32)))
    }

    private suspend fun kinds() = storage.usage().kinds

    private suspend fun messages(chat: ChatId = ChatId(this.chat)): List<ChatMessage> = history.messagesOf(chat)

    private fun ChatMessage.removed() =
        photo?.state == PhotoState.Removed || voice?.state == VoiceState.Removed || file?.state == FileState.Removed

    /** The bytes of a clear that nothing refused. */
    private fun ClearedContent.whole(): Long = bytes.also { assertTrue(all) }

    @Test
    fun theLargestChatsAreNamedAndGoWithTheirContent() = test {
        savedOnes()
        assertEquals(emptyList(), storage.usage().largest)
        val ids =
            (1..5).map { n ->
                chat = daos.chats.ensurePrivateChat(ByteArray(8) { (20 + n).toByte() }, 1)
                repeat(n) { own(photo = true, at = 1, delivered = true) }
                chat
            }
        own(photo = false, at = 1, delivered = true)
        theirFile(1)
        val usage = storage.usage()
        assertEquals(ids.reversed().take(StorageUsage.LARGEST_CHATS), usage.largest.map { it.chat.value })
        assertEquals(ChatAmount(ChatId(chat), 1_060, photos = 5, voice = 1, files = 1), usage.largest.first())
        assertEquals(
            usage.kinds.filterKeys { it != StoredKind.Saved }.values.sumOf { it.bytes },
            usage.largest.sumOf { it.bytes } + 10,
        )

        storage.clear(setOf(StoredKind.Photos))
        assertEquals(listOf(ChatAmount(ChatId(chat), 1_010, photos = 0, voice = 1, files = 1)), storage.usage().largest)
        storage.clear(StoredKind.entries.toSet())
        assertEquals(emptyList(), storage.usage().largest)
    }

    @Test
    fun eachKindGoesAloneAndTheNumberSaysWhatGoes() = test {
        assertEquals(emptyMap(), kinds())
        done(at = 1)
        waiting(at = 1)
        savedOnes()
        val all =
            mapOf(
                StoredKind.Photos to StoredAmount(30, 20),
                StoredKind.Voice to StoredAmount(30, 20),
                StoredKind.Files to StoredAmount(2_000, 1_000),
                StoredKind.Saved to StoredAmount(12, 12),
            )
        assertEquals(all, kinds())
        val outbox = daos.messages.outboxItems().first().size
        assertEquals(3, outbox)
        assertEquals(0, storage.clear(emptySet()).whole())

        var left = all
        for (kind in StoredKind.entries) {
            assertEquals(all.getValue(kind).clearable, storage.clear(setOf(kind)).whole(), "$kind")
            left =
                (left + (kind to all.getValue(kind).run { StoredAmount(bytes - clearable, 0) })).filterValues {
                    it.bytes > 0
                }
            assertEquals(left, kinds(), "after $kind")
        }
        assertEquals(outbox, daos.messages.outboxItems().first().size)
        assertEquals(1, onDisk.size, "the file that is offered")
        assertEquals(0, storage.clear(StoredKind.entries.toSet()).whole())
    }

    @Test
    fun savedMessagesStayWithEveryOtherKindChosen() = test {
        done(at = 1)
        savedOnes()
        storage.clear(StoredKind.entries.toSet() - StoredKind.Saved)
        assertEquals(mapOf(StoredKind.Saved to StoredAmount(12, 12)), kinds())
        assertTrue(messages(saved.chat()).none { it.removed() })
        assertEquals(1, onDisk.size)
    }

    @Test
    fun aPeriodTakesWhatIsOlderAndNeverWhatIsSavedOrWaits() = test {
        savedOnes()
        for (keeping in MediaKeeping.entries) {
            val period = keeping.period ?: 1_000.days
            now += 2_000.days.inWholeMilliseconds
            storage.setKeeping(MediaKeeping.Forever) // also sees the jump of the clock
            now += 1.days.inWholeMilliseconds
            done(at = now - (period + 1.milliseconds).inWholeMilliseconds)
            done(at = now - period.inWholeMilliseconds)
            waiting(at = 1)
            val before = kinds()

            storage.setKeeping(keeping)

            val goes = if (keeping == MediaKeeping.Forever) 0 else 1
            assertEquals(
                before.getValue(StoredKind.Photos).run { StoredAmount(bytes - 20 * goes, clearable - 20 * goes) },
                kinds()[StoredKind.Photos],
                "$keeping",
            )
            assertEquals(
                before.getValue(StoredKind.Voice).run { StoredAmount(bytes - 20 * goes, clearable - 20 * goes) },
                kinds()[StoredKind.Voice],
                "$keeping",
            )
            assertEquals(
                before.getValue(StoredKind.Files).run { StoredAmount(bytes - 1_000 * goes, clearable - 1_000 * goes) },
                kinds()[StoredKind.Files],
                "$keeping",
            )
            assertEquals(StoredAmount(12, 12), kinds()[StoredKind.Saved], "$keeping")
            // For the next period only what waits is left.
            storage.clear(setOf(StoredKind.Photos, StoredKind.Voice, StoredKind.Files))
        }
        assertEquals(3 * MediaKeeping.entries.size, daos.messages.outboxItems().first().size)
        assertTrue(messages(saved.chat()).none { it.removed() })
    }

    @Test
    fun foreverIsTheDefaultAndAnUnknownWordIsThatToo() = test {
        done(at = 1)
        for (value in listOf(null, "a day")) {
            value?.let { daos.settings.put(ContentRetention.KEY, it) }
            assertEquals(MediaKeeping.Forever, storage.keeping.first())
            retention.sweep(now)
            assertEquals(StoredAmount(20, 20), kinds()[StoredKind.Photos])
        }
        for (keeping in MediaKeeping.entries.reversed()) {
            storage.setKeeping(keeping)
            assertEquals(keeping, storage.keeping.first())
        }
    }

    private val hour = 60 * 60_000L
    private val day = 24 * hour

    /** A phone whose clock was right at [now], and content of now that a period of a week keeps until then. */
    private suspend fun keepsAWeek() {
        storage.setKeeping(MediaKeeping.Week)
        done(at = now)
    }

    /** At [atMs] by the clock: whether it was no jump, and whether the content is still there after it. */
    private suspend fun sweepAt(atMs: Long): Pair<Boolean, Boolean> =
        retention.sweep(atMs) to (kinds()[StoredKind.Photos] != null)

    private val refused = false to true
    private val nothingToRemove = true to true
    private val removed = true to false

    @Test
    fun whoOpensTheAppOnceAWeekGetsTheCleaningToo() = test {
        keepsAWeek()
        assertEquals(refused, sweepAt(now + 8 * day))
        assertEquals(removed, sweepAt(now + 15 * day))
        done(at = now + 15 * day)
        assertEquals(refused, sweepAt(now + 24 * day), "not twice in a row, and not never")
        assertEquals(removed, sweepAt(now + 31 * day))
    }

    @Test
    fun theSweepAfterARefusedOneNeedsAnHourOfTheClock() = test {
        keepsAWeek()
        val at = now + 9 * day
        assertEquals(refused, sweepAt(at))
        assertEquals(refused, sweepAt(at - 1), "before the last one")
        assertEquals(refused, sweepAt(at - 2 * day), "a little before it is no new start")
        // Many short starts neither remove nor put it off.
        for (minutes in listOf(0, 1, 30, 59)) assertEquals(refused, sweepAt(at + minutes * 60_000L), "$minutes")
        assertEquals(refused, sweepAt(at + hour - 1))
        assertEquals(removed, sweepAt(at + hour))
    }

    /** An hour with a wrong clock must not cost the photos. */
    @Test
    fun aClockThatWasAYearAheadAndIsRightAgainRemovesNothing() = test {
        keepsAWeek()
        assertEquals(refused, sweepAt(now + 365 * day))
        assertEquals(refused, sweepAt(now + hour), "far back")
        assertEquals(nothingToRemove, sweepAt(now + 2 * hour))
        assertEquals(nothingToRemove, sweepAt(now + 7 * day / 4))
    }

    @Test
    fun aClockThatGoesBackAndForthRemovesNothing() = test {
        keepsAWeek()
        for (ahead in listOf(8L, 60, 365, 5_000)) {
            assertEquals(refused, sweepAt(now + ahead * day), "$ahead days ahead")
            assertEquals(refused, sweepAt(now + hour), "back from $ahead")
        }
        assertEquals(refused, sweepAt(now - 90 * day))
        assertEquals(refused, sweepAt(now + hour), "the way back from the past is a jump too")
    }

    /**
     * The one it goes back to is as good as any other clock: a jump ahead from there is refused as the first one was.
     */
    @Test
    fun aClockThatGoesBackTwoDaysAndMoreStartsAnew() = test {
        keepsAWeek()
        val ahead = now + 60 * day
        assertEquals(refused, sweepAt(ahead))
        assertEquals(refused, sweepAt(ahead - 2 * day - 1))
        assertEquals(refused, sweepAt(ahead + 2 * day), "not the one after a refused one")
        assertEquals(removed, sweepAt(ahead + 2 * day + hour))
    }

    /** What is accepted: nobody can tell it from a phone that was off. */
    @Test
    fun aClockThatStaysWrongForAnHourIsBelieved() = test {
        keepsAWeek()
        assertEquals(refused, sweepAt(now + 365 * day))
        assertEquals(removed, sweepAt(now + 365 * day + hour))
    }

    /** Also with a kill before it removed anything: the next one is not refused for ever. */
    @Test
    fun aKillBetweenLeavesTheRefusalOrTheNextSweep() = test {
        keepsAWeek()
        val at = now + 9 * day
        // Killed before it could store that it was refused: as if it had not run.
        disk.fails = { "setting" in it && !it.trimStart().startsWith("SELECT") }
        retention.sweep(at)
        disk.works()
        assertEquals(refused, sweepAt(at + 60_000))
        // Another process: all it knows is in the database.
        val again =
            ContentRetention(DatabaseDaos.storage(database, disk, dispatchers), daos.files, store, daos.settings)
        // Killed after the clock was believed, before the first row went.
        disk.fails = { it.trimStart().startsWith("DELETE") || it.trimStart().startsWith("UPDATE") }
        again.sweep(at + 60_000 + hour)
        disk.works()
        assertEquals(StoredAmount(20, 20), kinds()[StoredKind.Photos])
        assertEquals(removed, sweepAt(at + 120_000 + hour))
    }

    @Test
    fun aTimeOfTheLastSweepThatCannotBeReadIsAJump() = test {
        for (stored in listOf("yesterday", "", " waits", "12 waits waits")) {
            storage.setKeeping(MediaKeeping.Week)
            done(at = 1)
            daos.settings.put(ContentRetention.SWEPT_KEY, stored)
            assertEquals(refused, sweepAt(now), stored)
            assertEquals(removed, sweepAt(now + hour), stored)
        }
    }

    /** By small steps the time is over. */
    @Test
    fun theSweepGoesByTheTimeItIsGiven() = test {
        storage.setKeeping(MediaKeeping.Week)
        done(at = now)
        repeat(7) {
            now += 1.days.inWholeMilliseconds
            retention.sweep(now)
        }
        retention.sweep(now)
        assertEquals(StoredAmount(20, 20), kinds()[StoredKind.Photos])
        retention.sweep(now + 1)
        assertEquals(emptyMap(), kinds())
        assertEquals(emptySet(), onDisk)
    }

    @Test
    fun filesThatAStopLeftGoWithTheNextStart() = test {
        done(at = 1)
        savedOnes()
        waiting(at = 1)
        killedBeforeDelete = true
        assertFailsWith<CancellationException> { storage.clear(setOf(StoredKind.Files)) }
        assertEquals(StoredAmount(1_000, 0), kinds()[StoredKind.Files], "the row went")
        assertEquals(3, onDisk.size)

        killedBeforeDelete = false
        killedAfterDelete = true
        assertFailsWith<CancellationException> { retention.sweep(now) }
        assertEquals(2, onDisk.size, "the saved file and the one that is offered")
        assertEquals(1, daos.files.left().first().size)

        killedAfterDelete = false
        retention.sweep(now)
        assertEquals(2, onDisk.size)
        assertEquals(0, daos.files.left().first().size)
    }

    /**
     * That the file gets smaller is in StorageDaoTest and NativeStorageTest: this database, in memory, has no pages to
     * give back.
     */
    @Test
    fun spaceThatAStopLeftGoesBackWithTheNextStart() = test {
        var asked = 0
        val vacuum = { sql: String -> ("incremental_vacuum" in sql).also { if (it) asked++ } }
        retention.giveBack()
        repeat(48) {
            daos.saved.insertPhotos(
                listOf(
                    NewSavedPhoto(
                        NewSaved(id(), "", 2, null),
                        NewPhoto(4, 3, "blur", null),
                        ByteArray(Photo.MAX_BYTES),
                    ),
                ),
            )
        }
        disk.fails = { vacuum(it) }
        assertEquals(48L * Photo.MAX_BYTES, storage.clear(setOf(StoredKind.Saved)).whole())
        assertEquals(1, asked)
        disk.fails = {
            vacuum(it)
            false
        }
        retention.sweep(now)
        assertEquals(1, asked, "not with the sweep, which is in the launch")
        retention.giveBack()
        assertEquals(2, asked)
    }

    /** The content is gone for the person then, and the rest is done later: the clear did what it said. */
    @Test
    fun aDatabaseThatRefusesTheCleaningUpDoesNotFailTheClear() = test {
        done(at = 1)
        var refused = 0
        disk.fails = {
            "incremental_vacuum" in it ||
                "file_left" in it && it.trimStart().startsWith("SELECT") && true.also { refused++ }
        }
        assertEquals(1_000, storage.clear(setOf(StoredKind.Files)).whole())
        assertEquals(1, refused)
        assertEquals(1, onDisk.size, "the file is still there")
        disk.works()
        retention.sweep(now)
        assertEquals(emptySet(), onDisk)
    }

    /** Its name is all that is left of it: its row and its key are gone. */
    @Test
    fun aFileThatCannotBeDeletedIsTriedAgainByTheNextSweep() = test {
        repeat(3) { theirFile(at = 1) }
        stuck = onDisk.first()
        assertEquals(3_000, storage.clear(setOf(StoredKind.Files)).whole())
        assertEquals(setOf(stuck), onDisk)
        assertEquals(listOf(stuck), daos.files.left().first(), "and only this one")
        retention.sweep(now)
        assertEquals(setOf(stuck), onDisk)
        stuck = null
        retention.sweep(now)
        assertEquals(emptySet(), onDisk)
        assertEquals(emptyList(), daos.files.left().first())
    }

    @Test
    fun aRefusedClearSaysSoAndCanBeDoneAgain() = test {
        done(at = 1)
        disk.fails = { "UPDATE media_message" in it }
        assertEquals(ClearedContent(0, all = false), storage.clear(setOf(StoredKind.Photos)))
        assertEquals(StoredAmount(20, 20), kinds()[StoredKind.Photos])
        disk.fails = { it.trimStart().startsWith("SELECT") }
        assertFailsWith<NotStoredException> { storage.usage() }
        disk.works()
        assertEquals(20, storage.clear(setOf(StoredKind.Photos)).whole())
    }

    /** The first batch is through then. */
    @Test
    fun aClearThatIsRefusedInTheMiddleCleansUpWhatWentAndIsDoneAgain() = test {
        repeat(40) { theirFile(at = 1) }
        var rows = 0
        disk.fails = { "UPDATE file_message SET state = 'REMOVED'" in it && ++rows > 20 }
        assertEquals(ClearedContent(16_000, all = false), storage.clear(setOf(StoredKind.Files)))
        assertEquals(StoredAmount(24_000, 24_000), kinds()[StoredKind.Files], "a batch is all or nothing")
        assertEquals(24, onDisk.size, "the files of the first batch went")
        disk.works()
        assertEquals(24_000, storage.clear(setOf(StoredKind.Files)).whole())
        assertEquals(emptySet(), onDisk)
    }

    /**
     * The phone is full at the photos: what is cheaper is gone by then, with its files, and what is after them is tried
     * too.
     */
    @Test
    fun aKindThatIsRefusedInTheMiddleDoesNotStopTheOthers() = test {
        done(at = 1)
        waiting(at = 1)
        savedOnes()
        repeat(38) { theirs(photo = true, at = 1) }
        daos.messages.insertIncomingMedia(NewIncoming(id(), chat, peer, 1, 1, 1, "", 1), media(photo = true)) { 1 }
        suspend fun outbox() = daos.messages.outboxItems().first().map { it.message_id.toList() to it.status }
        val outbox = outbox()
        val before = messages() + messages(saved.chat())
        assertEquals(StoredAmount(410, 400), kinds()[StoredKind.Photos])
        var photos = 0
        var filesThen = -1
        // The two voice notes, 16 photos, and 4 more of the second batch.
        disk.fails = { sql ->
            ("UPDATE media_message" in sql && ++photos > 2 + 20).also { if (it) filesThen = onDisk.size }
        }

        assertEquals(ClearedContent(1_000 + 20 + 160 + 12, all = false), storage.clear(StoredKind.entries.toSet()))

        assertEquals(2 + 21, photos, "one refusal, and no third batch")
        assertEquals(
            2,
            filesThen,
            "the file of the first kind was gone from the disk before: the offered one and the saved one are left",
        )
        disk.works()
        assertEquals(
            mapOf(
                StoredKind.Photos to StoredAmount(250, 240),
                StoredKind.Voice to StoredAmount(10, 0),
                StoredKind.Files to StoredAmount(1_000, 0),
            ),
            kinds(),
        )
        assertEquals(1, onDisk.size, "the one that is offered")
        // What waits is as it was, and no message went.
        assertEquals(outbox, outbox())
        val after = messages() + messages(saved.chat())
        assertEquals(before.map(ChatMessage::key), after.map(ChatMessage::key))
        assertEquals(1, after.count { it.photo?.state == PhotoState.Receiving }, "still coming")
        assertEquals(240, storage.clear(StoredKind.entries.toSet()).whole())
    }

    /** A person who did not choose Saved messages keeps them, also when the rest goes wrong. */
    @Test
    fun aRefusalClearsNothingThatWasNotChosen() = test {
        done(at = 1)
        savedOnes()
        disk.fails = { "UPDATE media_message" in it }
        assertEquals(ClearedContent(1_000, all = false), storage.clear(setOf(StoredKind.Photos, StoredKind.Files)))
        disk.works()
        assertEquals(
            mapOf(
                StoredKind.Photos to StoredAmount(20, 20),
                StoredKind.Voice to StoredAmount(20, 20),
                StoredKind.Saved to StoredAmount(12, 12),
            ),
            kinds(),
        )
    }

    /**
     * A wipe seals the database, which ends every call with a cancellation: nothing is tried after it. A mistake of
     * ours is not hidden either.
     */
    @Test
    fun aSealedDatabaseAndAMistakeEndTheClear() = test {
        for (e in listOf(CancellationException("sealed"), IllegalStateException("ours"))) {
            done(at = 1)
            var after = 0
            disk.fails = { sql ->
                if ("UPDATE media_message" in sql) after++
                if ("UPDATE file_message SET state = 'REMOVED'" in sql) throw e
                false
            }
            assertEquals(
                e.message,
                assertFailsWith<IllegalStateException> { storage.clear(StoredKind.entries.toSet()) }.message,
            )
            assertEquals(0, after)
            disk.works()
            // The next one does not wait for the one that ended.
            assertEquals(1_040, storage.clear(StoredKind.entries.toSet()).whole())
        }
    }

    @Test
    fun theSizesWaitForAClearThatRunsAndShowWhatIsLeft() = test {
        done(at = 1)
        coroutineScope {
            val disk = CompletableDeferred<Unit>().also { hold = it }
            val page = launch(Dispatchers.Unconfined) { storage.clear(StoredKind.entries.toSet()) }
            val usage = async(Dispatchers.Unconfined) { storage.usage() }
            // The page is left: the clear goes on, and the sizes still wait for it.
            page.cancel()
            val early = usage.isCompleted || page.isCompleted
            // Before the check: a failed one would wait for the clear for ever.
            disk.complete(Unit)
            assertFalse(early)
            assertEquals(emptyMap(), usage.await().kinds)
        }
        assertEquals(emptySet(), onDisk)
    }

    /** More than one batch, so the rows go in several transactions. */
    @Test
    fun manyGoTooAndEachIsCounted() = test {
        repeat(40) { theirs(photo = true, at = 1) }
        assertEquals(StoredAmount(400, 400), kinds()[StoredKind.Photos])
        assertEquals(400, storage.clear(setOf(StoredKind.Photos)).whole())
        assertEquals(emptyMap(), kinds())
    }

    @Test
    fun theMessagesStayAndSayRemovedInAChatAndInSaved() = test {
        done(at = 1)
        savedOnes()
        val notes = saved.chat()
        val before = messages() + messages(notes)
        assertEquals(8, before.size)
        assertTrue(before.none { it.removed() })
        storage.clear(StoredKind.entries.toSet())

        val after = messages() + messages(notes)
        assertEquals(before.map(ChatMessage::key), after.map(ChatMessage::key))
        assertTrue(after.all { it.removed() && !it.needsUpdate })
        assertEquals(
            before.map { it.photo?.run { listOf(width, height, blurhash) } },
            after.map { it.photo?.run { listOf(width, height, blurhash) } },
        )
        assertEquals(
            before.map { it.voice?.run { duration to waveform } },
            after.map { it.voice?.run { duration to waveform } },
        )
        assertEquals(before.map { it.file?.run { name to size } }, after.map { it.file?.run { name to size } })
        assertTrue(
            after.all {
                (it.photo?.partsHere ?: it.voice?.partsHere ?: 0) == 0 &&
                    (it.file?.bytesHere ?: 0L) == 0L &&
                    it.file?.canAskAgain != true
            },
        )
        // Whatever plays, shows or forwards them gets nothing.
        for (key in messages(notes).map(ChatMessage::key)) {
            assertNull(saved.voiceContent(key))
            assertNull(saved.photoContent(key))
            assertNull(saved.openableFile(key))
        }
    }

    @Test
    fun theOtherChoicesAndNumbers() = test {
        assertEquals(FileDownloads.AfterTap, storage.fileDownloads.first())
        for (choice in FileDownloads.entries.reversed()) {
            storage.setFileDownloads(choice)
            assertEquals(choice, storage.fileDownloads.first())
        }
        assertEquals(0, storage.passedOn.first())
        relayed.value = 5
        assertEquals(5, storage.passedOn.first())
        val usage = storage.usage()
        assertEquals(7, usage.free)
        assertTrue(usage.other > 0)
        assertEquals(usage.other, usage.total)
        free = null
        assertNull(storage.usage().free)
    }
}
