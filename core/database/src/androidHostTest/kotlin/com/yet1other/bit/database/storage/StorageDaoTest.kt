package com.yet1other.bit.database.storage

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileSays
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.PeerFileEvent
import com.yet1other.bit.database.file.model.PeerOffer
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.PartResult
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.database.message.model.SentAgain
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.storage.model.ContentKind
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/**
 * What may go from this phone and what stays (ADR-063 §1), for a clear and for a keep period alike, and that nothing of
 * it comes back (§2).
 */
class StorageDaoTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined)
    private val daos = DatabaseDaos.create(database, dispatchers)
    private val storage = DatabaseDaos.storage(database, driver, dispatchers)
    private val messages = daos.messages
    private val files = daos.files
    private var peer = ByteArray(8) { 7 }
    private var chat = 0L
    private var next = 1

    private fun id(n: Int = next++) = ByteArray(16) { if (it < 12) 1 else (n ushr (8 * (15 - it))).toByte() }

    private fun test(block: suspend () -> Unit) = runTest {
        chat = daos.chats.ensurePrivateChat(peer, 1)
        block()
    }

    private val content = ByteArray(9_000) { (it % 251).toByte() }
    private val chunks = listOf(content.copyOfRange(0, 8_192), content.copyOfRange(8_192, 9_000))

    private fun media(photo: Boolean) =
        if (photo) {
            NewMedia(
                "image/jpeg",
                content.size,
                parts = 2,
                sha256 = ByteArray(32),
                photo = NewPhoto(4, 3, "blur", null),
            )
        } else {
            NewMedia(
                "audio/opus",
                content.size,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 6_000,
                waveform = byteArrayOf(1, 2, 3),
            )
        }

    private class Own(val id: ByteArray, val parts: List<ByteArray>)

    private suspend fun own(photo: Boolean, sentAt: Long = 10): Own {
        val new = Own(id(), listOf(id(), id()))
        val message = NewOutgoing(new.id, chat, peer, "", sentAt, sentAt + 100, MessageStatus.SENDING)
        val parts = chunks.mapIndexed { i, data -> NewPart(i, new.parts[i], data) }
        if (photo)
            messages.insertOutgoingPhotos(listOf(NewOwnPhoto(message, media(true), parts))) { _, _ -> ByteArray(1) }
        else messages.insertOutgoingMedia(message, media(false), parts, { ByteArray(1) }, { ByteArray(1) })
        return new
    }

    private suspend fun Own.delivered() = apply { (parts + id).forEach { messages.markDelivered(it, atMs = 20) } }

    private suspend fun again(id: ByteArray) =
        messages.sendAgain(
            chat,
            id,
            999,
            { true },
            { MessageStatus.SENDING },
            { _, _ -> ByteArray(1) },
            { ByteArray(1) },
        )

    /** [parts] of it came. */
    private suspend fun theirs(
        photo: Boolean,
        parts: Int = 2,
        cameAt: Long = 12,
        id: ByteArray = id(),
        partIds: List<ByteArray> = listOf(id(), id()),
    ): ByteArray {
        message(id, photo)
        for (i in 0 until parts) part(id, i, cameAt, partIds[i])
        seen(id)
        return id
    }

    private suspend fun message(id: ByteArray, photo: Boolean, at: Long = 11) =
        messages.insertIncomingMedia(NewIncoming(id, chat, peer, 1, 10, at, "", 1), media(photo)) { 10 }

    private suspend fun part(message: ByteArray, index: Int, at: Long = 12, id: ByteArray = id()) =
        messages.applyPeerPart(
            PeerPart(id, message, peer, index, chunks[index], at),
            { ByteArray(32) },
            { _, _, _ -> true },
            staleUpToMs = -1,
        )

    private fun source(nowMs: Long) =
        FileEventSource(nowMs, nowMs + 1_000, { id() }) { _, _, _, says -> says.name.encodeToByteArray() }

    private fun file(event: ByteArray = id(), version: Long = 5, sha: Int = 0) =
        NewFile(
            event,
            "a.pdf",
            SIZE,
            ByteArray(32) { sha.toByte() },
            ByteArray(32) { version.toByte() },
            10,
            version,
            expiresAtMs = 1_000,
        )

    private class OwnFile(val id: ByteArray, val offer: ByteArray)

    private suspend fun ownFile(sentAt: Long = 10): OwnFile {
        val new = OwnFile(id(), id())
        files.offer(
            NewOutgoing(new.id, chat, peer, "", sentAt, sentAt + 100, MessageStatus.SENDING),
            file(new.offer),
            StoredAt("own-${next++}", ByteArray(32)),
        ) {
            ByteArray(1)
        }
        return new
    }

    private suspend fun offered(id: ByteArray, file: NewFile = file(), at: Long = 11) =
        files.offered(NewIncoming(id, chat, peer, 1, 1, at, "", 0), file, source(at)) { 1 }

    private suspend fun theirFile(wanted: Boolean = true, came: Boolean = true, at: Long = 12): ByteArray {
        val id = id()
        offered(id)
        val name = "their-${next++}"
        if (wanted) assertNotNull(files.accept(chat, id, StoredAt(name, ByteArray(32)), room = true, source(at)))
        if (came) assertNotNull(files.came(id, 5, name, matches = true, source(at)))
        seen(id)
        return id
    }

    /** Read long ago, so that only the coming counts. */
    private fun seen(id: ByteArray, yes: Boolean = true) {
        val unread = if (yes) 0 else 1
        driver.execute(
            null,
            "UPDATE private_message SET unread = $unread WHERE hex(message_id) = '${id.toHexString().uppercase()}'",
            0,
        )
    }

    private suspend fun says(says: FileSays, about: ByteArray, version: Long = 9) =
        files.apply(PeerFileEvent(id(), about, peer, 5, version, says), source(20))

    private suspend fun saved(n: Int = 1) {
        daos.saved.insertVoice(NewSaved(id(), "", 1, null), NewSavedVoice(2, 1_000, byteArrayOf(1), ByteArray(100 * n)))
        daos.saved.insertPhotos(
            listOf(NewSavedPhoto(NewSaved(id(), "caption", 2, null), NewPhoto(4, 3, "blur", null), ByteArray(200 * n))),
        )
        daos.saved.insertFile(
            NewSavedFile(NewSaved(id(), "", 3, null), "s.pdf", 300L * n, "saved-${next++}", ByteArray(32)),
        )
    }

    private suspend fun amount(kind: String) =
        storage.amounts().contents.firstOrNull { it.kind == kind }?.let { it.bytes to it.removable }

    private suspend fun clear(vararg kinds: String) = kinds.sumOf { kind ->
        var sum = 0L
        do {
            val batch = storage.removeBatch(kind).also { sum += it.bytes }
        } while (batch.items > 0)
        sum
    }

    /** Everything a period may take: the time is far ahead. */
    private suspend fun keepPeriod(before: Long = Long.MAX_VALUE): Long {
        var sum = 0L
        do {
            val batch = storage.removeBatchBefore("keep") { before }.also { sum += it.bytes }
        } while (batch.items > 0)
        return sum
    }

    /** Neither way takes [id], and the numbers say so. */
    private suspend fun stays(kind: String, why: String) {
        val before = amount(kind)
        assertEquals(0L, before?.second, "$why: the number")
        assertEquals(0, clear(*KINDS), "$why: a clear")
        assertEquals(0, keepPeriod(), "$why: a period")
        assertEquals(before, amount(kind), why)
    }

    private fun kindOf(photo: Boolean) = if (photo) ContentKind.PHOTO else ContentKind.VOICE

    @Test
    fun anOwnPhotoOrVoiceNoteStaysUntilThePeerHasAllOfIt() = test {
        for (photo in listOf(true, false)) {
            val own = own(photo)
            val kind = kindOf(photo)
            stays(kind, "waits")
            messages.markInFlight(own.id)
            messages.markSent(own.id)
            stays(kind, "sent, not acked")
            own.parts.forEach { messages.markDelivered(it, 20) }
            stays(kind, "the parts are there, the message is not acked")
            messages.markDelivered(own.id, 20)
            assertEquals(9_000L to 9_000L, amount(kind))
            assertEquals(9_000, clear(kind))
            assertNull(amount(kind))
            assertNull(messages.mediaContent(own.id))
            assertNull(messages.mediaArrived(own.id))
        }
    }

    /** Also when every entry is closed: the Outbox goes by the status. */
    @Test
    fun whatIsNotDeliveredStaysWhateverItsEntriesSay() = test {
        val own = own(photo = true).delivered()
        for (status in listOf("QUEUED", "SENDING", "SENT", "FAILED")) {
            driver.execute(null, "UPDATE private_message SET status = '$status'", 0)
            assertEquals(1, messages.outboxItems().first().size)
            stays(ContentKind.PHOTO, status)
        }
        driver.execute(null, "UPDATE private_message SET status = 'READ'", 0)
        assertEquals(9_000, clear(ContentKind.PHOTO))
        assertEquals("REMOVED", messages.media(own.id)?.state)
    }

    /** The read mark can come before the ack of the message is stored. */
    @Test
    fun readAloneIsNotEnough() = test {
        val own = own(photo = true)
        own.parts.forEach { messages.markDelivered(it, 20) }
        messages.applyPeerRead(peer, own.id, 21)
        assertEquals(MessageStatus.READ, status(own.id))
        stays(ContentKind.PHOTO, "read, and its entry waits for the ack")
        messages.markDelivered(own.id, 22)
        assertEquals(9_000, clear(ContentKind.PHOTO))
    }

    @Test
    fun whatFailedStaysAndCanBeSentAgain() = test {
        val photo = own(photo = true)
        val voice = own(photo = false)
        val file = ownFile()
        messages.expireOwn(nowMs = 500)
        files.end(nowMs = 5_000)
        assertEquals(listOf(MessageStatus.FAILED), listOf(photo.id, voice.id, file.id).map { status(it) }.distinct())
        assertEquals("EXPIRED", files.file(file.id)?.state)
        assertEquals(3, messages.outboxItems().first().size)

        for (kind in PRIVATE) stays(kind, "failed")

        assertIs<SentAgain.Waits>(again(photo.id))
        assertIs<SentAgain.Waits>(again(voice.id))
        assertContentEquals(content, messages.mediaContent(photo.id))
        val change =
            files.offerAgain(chat, file.id, { MessageStatus.SENDING }) {
                com.yet1other.bit.database.file.model.NewOffer(file(version = 6), ByteArray(1))
            }
        assertNotNull(assertNotNull(change).file.stored_name)
        for (kind in PRIVATE) stays(kind, "sent again")
    }

    /** Whatever the Outbox shows stays, in every state a message goes through. */
    @Test
    fun nothingThatTheOutboxShowsGoes() = test {
        own(photo = true)
        own(photo = false).also { messages.markInFlight(it.id) }
        own(photo = true).also { messages.markDelivered(it.id, 20) }
        ownFile()
        ownFile().also { messages.markInFlight(it.offer) }
        own(photo = true, sentAt = -1_000)
        ownFile(sentAt = -1_000)
        messages.expireOwn(0)
        val shown = messages.outboxItems().first().map { it.message_id.toList() }
        assertEquals(7, shown.size)

        clear(*KINDS)
        keepPeriod()

        assertEquals(shown, messages.outboxItems().first().map { it.message_id.toList() })
        assertEquals(4, shown.count { messages.mediaContent(it.toByteArray()) != null })
        assertEquals(3, shown.count { files.file(it.toByteArray())?.stored_name != null })
    }

    @Test
    fun anOwnFileStaysWhileItsOfferStands() = test {
        val file = ownFile()
        stays(ContentKind.FILE, "the offer waits")
        messages.markDelivered(file.offer, 20)
        stays(ContentKind.FILE, "the peer may tap it")
        assertNotNull(says(FileSays.ACCEPT, file.id, 1))
        stays(ContentKind.FILE, "on its way")
        assertNotNull(says(FileSays.CANCEL, file.id, 2))
        stays(ContentKind.FILE, "stopped by the peer, who may ask again")
        assertNotNull(says(FileSays.ACCEPT, file.id, 3))
        assertNotNull(says(FileSays.COMPLETE, file.id, 4))
        assertEquals(SIZE to SIZE, amount(ContentKind.FILE))
        assertEquals(SIZE, clear(ContentKind.FILE))
        for (says in listOf(FileSays.CANCEL, FileSays.DECLINE, FileSays.OVER, FileSays.COMPLETE)) assertNull(
            says(says, file.id, 5),
            "$says",
        )
        assertEquals("REMOVED", files.file(file.id)?.state)
    }

    @Test
    fun anOwnFileGoesWhenItsOfferIsOver() = test {
        val ended = ownFile().also { messages.markDelivered(it.offer, 20) }
        files.end(nowMs = 5_000)
        assertEquals("EXPIRED", files.file(ended.id)?.state)
        val back = ownFile()
        assertNotNull(files.cancel(chat, back.id, source(20)))
        assertEquals(emptyList(), messages.outboxItems().first())
        assertEquals(2 * SIZE to 2 * SIZE, amount(ContentKind.FILE))
        assertEquals(2 * SIZE, keepPeriod())
    }

    @Test
    fun whatIsStillComingStays() = test {
        theirs(photo = true, parts = 1)
        theirs(photo = false, parts = 1)
        val file = theirFile(came = false)
        files.arrived(file, 5, assertNotNull(files.file(file)?.stored_name), 4)

        assertEquals(8_192L to 0L, amount(ContentKind.PHOTO))
        assertEquals(8_192L to 0L, amount(ContentKind.VOICE))
        assertEquals(40L to 0L, amount(ContentKind.FILE))
        for (kind in PRIVATE) stays(kind, "still coming")
    }

    /** Each choice of kinds but Saved, and every period. */
    @Test
    fun savedMessagesGoOnlyWhenTheyAreChosen() = test {
        saved()
        assertEquals(600L to 600L, amount(ContentKind.SAVED))
        for (choice in 0 until (1 shl PRIVATE.size)) clear(
            *PRIVATE.filterIndexed { i, _ -> choice shr i and 1 == 1 }.toTypedArray(),
        )
        for (before in listOf(0L, 5L, Long.MAX_VALUE)) assertEquals(0, keepPeriod(before))
        assertEquals(600L to 600L, amount(ContentKind.SAVED))

        theirs(photo = true)
        assertEquals(600, clear(ContentKind.SAVED))
        assertNull(amount(ContentKind.SAVED))
        assertEquals(9_000L to 9_000L, amount(ContentKind.PHOTO), "and nothing else with them")
        assertEquals(3, daos.saved.messages().first().size, "the messages stay")
        assertEquals("caption", daos.saved.messages().first().first { it.photo_width != null }.body)
        assertEquals(1, files.left().first().size)
    }

    /** Each chat with the bytes and the items that have content here. */
    private suspend fun chats() =
        storage.amounts().chats.map { Triple(it.chatId, it.bytes, it.items.filterValues { n -> n > 0 }) }

    @Test
    fun theChatsHaveWhatIsHereOfThem() = test {
        val small = chat
        val large = daos.chats.ensurePrivateChat(ByteArray(8) { 8 }, 1)
        val equal = daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, 1)
        daos.chats.ensurePrivateChat(ByteArray(8) { 10 }, 1)
        assertEquals(emptyList(), chats())
        saved(100)
        assertEquals(emptyList(), chats(), "Saved messages are a kind, not a chat")

        theirs(photo = true, parts = 1)
        theirs(photo = false, parts = 0)
        theirFile(came = false)
        assertEquals(
            listOf(Triple(small, 8_192L, mapOf(ContentKind.PHOTO to 1))),
            chats(),
            "a part counts with what came of it, and nothing is no item",
        )

        chat = equal
        peer = ByteArray(8) { 9 }
        theirs(photo = false, parts = 1)
        assertEquals(listOf(small, equal), chats().map { it.first }, "two that are equal stay in one order")

        chat = large
        peer = ByteArray(8) { 8 }
        own(photo = true)
        theirs(photo = true)
        own(photo = false)
        ownFile()
        assertEquals(
            Triple(large, 27_000 + SIZE, mapOf(ContentKind.PHOTO to 2, ContentKind.VOICE to 1, ContentKind.FILE to 1)),
            chats().first(),
        )
        assertEquals(listOf(large, small, equal), chats().map { it.first })
        val all = storage.amounts()
        assertEquals(
            all.contents.filter { it.kind != ContentKind.SAVED }.sumOf { it.bytes },
            all.chats.sumOf { it.bytes },
        )
    }

    @Test
    fun aChatWhoseContentIsGoneIsNotListed() = test {
        theirs(photo = true)
        own(photo = false).delivered()
        theirFile()
        assertEquals(1, chats().size)
        clear(ContentKind.PHOTO)
        assertEquals(mapOf(ContentKind.VOICE to 1, ContentKind.FILE to 1), chats().single().third)
        clear(ContentKind.VOICE, ContentKind.FILE)
        assertEquals(emptyList(), chats())
    }

    @Test
    fun theNumberIsWhatGoes() = test {
        own(photo = true).delivered()
        own(photo = true)
        theirs(photo = true)
        theirs(photo = true, parts = 1)
        own(photo = false).delivered()
        ownFile()
        theirFile()
        theirFile(came = false)
        repeat(40) { theirs(photo = false) }
        saved(3)
        val promised = KINDS.associateWith { assertNotNull(amount(it), it) }

        for (kind in KINDS) assertEquals(promised.getValue(kind).second, clear(kind), kind)

        for (kind in KINDS) {
            val (bytes, removable) = promised.getValue(kind)
            assertEquals((bytes - removable to 0L).takeIf { bytes > removable }, amount(kind), kind)
        }
        assertEquals(41 * 9_000L, promised.getValue(ContentKind.VOICE).second)
    }

    @Test
    fun aBatchIsSmall() = test {
        repeat(20) { theirs(photo = true) }
        assertEquals(listOf(16, 4, 0), List(3) { storage.removeBatch(ContentKind.PHOTO).items })
    }

    /** A peer's from when it was whole here, not from its message; an own one from when it was sent. */
    @Test
    fun thePeriodCountsFromWhenItWasWhole() = test {
        val late = theirs(photo = true, cameAt = 300)
        val early = theirs(photo = false, cameAt = 100)
        val lateFile = theirFile(at = 300)
        val earlyFile = theirFile(at = 100)
        val ownOld = own(photo = true, sentAt = 100).delivered()
        val ownNew = own(photo = true, sentAt = 300).delivered()

        assertEquals(0, keepPeriod(before = 100), "not before the end of the period")
        assertEquals(9_000 + SIZE + 9_000, keepPeriod(before = 101))

        assertEquals(
            listOf("COMPLETE", "REMOVED", "REMOVED", "COMPLETE"),
            listOf(late, early, ownOld.id, ownNew.id).map { messages.media(it)?.state },
        )
        assertEquals(listOf("COMPLETE", "REMOVED"), listOf(lateFile, earlyFile).map { files.file(it)?.state })
    }

    /**
     * What the user never saw stays, however old it is, and then the time counts from the reading. A clear is asked
     * for, so it takes it.
     */
    @Test
    fun aPeriodLeavesWhatIsNotReadAndCountsFromTheReading() = test {
        val photo = theirs(photo = true, cameAt = 100).also { seen(it, yes = false) }
        val voice = theirs(photo = false, cameAt = 100).also { seen(it, yes = false) }
        val file = theirFile(at = 100).also { seen(it, yes = false) }
        val all = listOf(ContentKind.PHOTO, ContentKind.VOICE, ContentKind.FILE).map { amount(it) }
        assertEquals(listOf(9_000L to 9_000L, 9_000L to 9_000L, SIZE to SIZE), all, "a clear may take it")
        assertEquals(0, keepPeriod())

        for (id in listOf(photo, voice, file)) messages.markReadUpTo(chat, id, tellPeer = false, nowMs = 500)

        assertEquals(0, keepPeriod(before = 500))
        assertEquals(18_000 + SIZE, keepPeriod(before = 501))
        theirs(photo = true).also { seen(it, yes = false) }
        assertEquals(9_000, clear(ContentKind.PHOTO))
    }

    /** The later of the two: whole after the reading, and a reading under a clock that went back. */
    @Test
    fun theReadingNeverMakesItOlder() = test {
        val id = id()
        message(id, photo = true)
        part(id, 0, at = 100)
        messages.markReadUpTo(chat, id, tellPeer = false, nowMs = 200)
        assertEquals("RECEIVING", messages.media(id)?.state)
        part(id, 1, at = 300)
        assertEquals(0, keepPeriod(before = 300), "whole at 300")
        val back = theirs(photo = false, cameAt = 300).also { seen(it, yes = false) }
        messages.markReadUpTo(chat, back, tellPeer = false, nowMs = 50)
        assertEquals(0, keepPeriod(before = 300))
        assertEquals(18_000, keepPeriod(before = 301))
    }

    /** Only up to the place on the screen; what was read before is not read once more. */
    @Test
    fun onlyWhatIsReadNowCountsFromNow() = test {
        val read = theirs(photo = true, cameAt = 100)
        val (now, later) = List(2) { theirs(photo = true, cameAt = 100).also { seen(it, yes = false) } }
        messages.markReadUpTo(chat, now, tellPeer = false, nowMs = 500)
        assertEquals(9_000, keepPeriod(before = 101))
        assertEquals(
            listOf("REMOVED", "COMPLETE", "COMPLETE"),
            listOf(read, now, later).map { messages.media(it)?.state },
        )
        assertEquals(9_000, keepPeriod(), "the last one is not read")
        assertEquals("COMPLETE", messages.media(later)?.state)
    }

    /** Whole or sent after now, by a clock that was ahead for a while. */
    @Test
    fun whatIsFromTheFutureStays() = test {
        theirs(photo = true, cameAt = 900)
        theirFile(at = 900)
        own(photo = false, sentAt = 900).delivered()
        assertEquals(0, keepPeriod(before = 500))
        assertEquals(listOf(9_000L to 9_000L, 9_000L to 9_000L, SIZE to SIZE), PRIVATE.map { amount(it) })
    }

    /** The peer may have read the message while the ack of a part is not here: the part is still to be sent. */
    @Test
    fun anOpenEntryOfAPartIsEnoughToStay() = test {
        for (photo in listOf(true, false)) {
            val own = own(photo)
            messages.markDelivered(own.id, 20)
            messages.markDelivered(own.parts[0], 20)
            for (status in listOf("DELIVERED", "READ")) {
                driver.execute(null, "UPDATE private_message SET status = '$status'", 0)
                stays(kindOf(photo), "$status with a part to go")
            }
            messages.markDelivered(own.parts[1], 20)
            assertEquals(9_000, clear(kindOf(photo)))
        }
    }

    /** A block ends what waits; after an unblock Send again needs it. */
    @Test
    fun whatABlockEndedStays() = test {
        val photo = own(photo = true)
        val voice = own(photo = false)
        val file = ownFile()
        val asked =
            ownFile().also {
                messages.markDelivered(it.offer, 20)
                assertNotNull(says(FileSays.ACCEPT, it.id, 1))
            }
        daos.blocks.block(peer, nowMs = 30)
        val waited = amount(ContentKind.FILE)
        assertEquals(2 * SIZE to SIZE, waited, "the one whose offer had come is over")
        assertEquals(SIZE, clear(*KINDS))
        assertEquals("REMOVED", files.file(asked.id)?.state)
        for (kind in PRIVATE) stays(kind, "blocked")

        daos.blocks.unblock(peer)
        for (kind in PRIVATE) stays(kind, "unblocked")
        assertIs<SentAgain.Waits>(again(photo.id))
        assertIs<SentAgain.Waits>(again(voice.id))
        val change =
            files.offerAgain(chat, file.id, { MessageStatus.SENDING }) {
                com.yet1other.bit.database.file.model.NewOffer(file(version = 6), ByteArray(1))
            }
        assertNotNull(assertNotNull(change).file.stored_name)
        for (kind in PRIVATE) stays(kind, "sent again")
    }

    /** The period is read in the transaction that removes. */
    @Test
    fun aPeriodTakenBackRemovesNothingMore() = test {
        repeat(20) { theirs(photo = true) }
        daos.settings.put("keep", "short")
        val cut = { value: String? -> if (value == "short") Long.MAX_VALUE else null }
        assertEquals(16, storage.removeBatchBefore("keep", cut).items)
        daos.settings.put("keep", "forever")
        assertEquals(0, storage.removeBatchBefore("keep", cut).items)
        assertEquals(4 * 9_000L, amount(ContentKind.PHOTO)?.first)
    }

    @Test
    fun aRemovedPhotoOrVoiceNoteThatComesAgainIsAckedAndNotStored() = test {
        for (photo in listOf(true, false)) {
            val parts = listOf(id(), id())
            val id = theirs(photo, partIds = parts)
            assertEquals(9_000, clear(kindOf(photo)))
            assertEquals(setOf(id.toList()) + parts.map { it.toList() }, owed(), "what is owed for it stays")
            messages.deletePendingAcks(peer, messages.pendingAcks(peer))

            assertEquals(false, message(id, photo, at = 500))
            assertEquals(PartResult.Ignored, part(id, 0, id = parts[0]))
            assertEquals(PartResult.Ignored, part(id, 1, id = parts[1]))

            assertEquals(setOf(id.toList()) + parts.map { it.toList() }, owed())
            messages.deletePendingAcks(peer, messages.pendingAcks(peer))
            assertEquals("REMOVED", messages.media(id)?.state)
            assertEquals(0, messages.expirePeerMedia(Long.MAX_VALUE), "it waits for nothing")
            assertNull(amount(kindOf(photo)))
        }
    }

    @Test
    fun aRemovedFileThatIsOfferedAgainIsAnsweredAsWhole() = test {
        val id = theirFile()
        clear(ContentKind.FILE)
        val name = files.left().first()
        assertEquals(1, name.size)

        val again = assertIs<PeerOffer.Again>(offered(id, file(version = 6)))
        assertEquals("COMPLETE", payload(assertNotNull(again.change.event).event.eventId))
        assertEquals("REMOVED", files.file(id)?.state)
        assertNull(files.file(id)?.stored_name)

        val other = file(version = 7, sha = 3)
        assertIs<PeerOffer.Known>(offered(id, other))
        assertEquals(true, other.event.toList() in owed(), "acked")
        assertEquals(6, files.file(id)?.offer)
        assertNull(
            files.accept(chat, id, StoredAt("new", ByteArray(32)), room = true, source(30)),
            "it cannot be asked for",
        )
        for (says in listOf(FileSays.CANCEL, FileSays.OVER)) assertNull(
            files.apply(PeerFileEvent(id(), id, peer, 6, 9, says), source(30)),
        )
        assertEquals(emptyList(), files.end(5_000))
        assertEquals("REMOVED", files.file(id)?.state)
    }

    @Test
    fun aPeerThatAsksForARemovedFileHearsThatTheOfferIsOver() = test {
        val own = ownFile().also { messages.markDelivered(it.offer, 20) }
        files.end(nowMs = 5_000)
        clear(ContentKind.FILE)
        val change = assertNotNull(says(FileSays.ACCEPT, own.id))
        assertEquals("OVER", payload(assertNotNull(change.event).event.eventId))
        for (says in listOf(FileSays.COMPLETE, FileSays.CANCEL, FileSays.DECLINE, FileSays.OVER)) assertNull(
            says(says, own.id, version = 10),
            "$says",
        )
        assertEquals("REMOVED", files.file(own.id)?.state)
        assertNull(files.offerAgain(chat, own.id, { MessageStatus.SENDING }) { error("not asked") })
        assertNull(files.cancel(chat, own.id, source(30)))
    }

    /** The peer does not learn of it: no entry, and no ack that was not owed. */
    @Test
    fun removingTellsNobody() = test {
        own(photo = true).delivered()
        theirs(photo = false)
        theirFile()
        ownFile().also {
            messages.markDelivered(it.offer, 20)
            says(FileSays.COMPLETE, it.id)
        }
        val before = count("outbox") to count("pending_ack")
        clear(*KINDS)
        assertEquals(before, count("outbox") to count("pending_ack"))
        assertEquals(emptyList(), messages.outboxItems().first())
    }

    /** Send again, reactions and both deletes of messages whose content is gone. */
    @Test
    fun aRemovedItemIsStillAMessage() = test {
        val own = own(photo = true).delivered()
        val theirs = theirs(photo = false)
        clear(*KINDS)

        assertIs<SentAgain.NotInOutbox>(again(own.id))
        messages.markDelivered(own.parts[0], 30)
        assertEquals("REMOVED", messages.media(own.id)?.state)
        val react = com.yet1other.bit.database.message.model.OwnReactions(id(), theirs, listOf("x"), 1, 2)
        assertIs<com.yet1other.bit.database.message.model.OwnReactionsResult.Committed>(
            messages.setOwnReactions(react, { 1 }) { ByteArray(1) },
        )
        val edit = com.yet1other.bit.database.message.model.OwnEdit(chat, own.id, null, id(), 40, 50, caption = "new")
        assertIs<com.yet1other.bit.database.message.model.OwnEditResult.Committed>(
            messages.editOwn(edit, { true }, { 1 }) { _, _ -> ByteArray(1) },
        )
        val deleted = messages.deleteOnThisPhone(listOf(own.id, theirs), 60)
        assertEquals(2, assertIs<com.yet1other.bit.database.message.model.DeleteResult.Committed>(deleted).deleted)
        assertEquals(0, count("media_message"))
    }

    private suspend fun owed() = messages.pendingAcks(peer).mapTo(HashSet()) { it.toList() }

    private fun status(id: ByteArray) =
        one("SELECT status FROM private_message WHERE hex(message_id) = '${id.toHexString().uppercase()}'")

    private fun payload(event: ByteArray) =
        one("SELECT CAST(payload AS TEXT) FROM outbox WHERE hex(message_id) = '${event.toHexString().uppercase()}'")

    private fun count(table: String) = one("SELECT count(*) FROM $table")?.toInt()

    private fun one(sql: String): String? =
        driver.executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

    private companion object {
        const val SIZE = 100L
        val PRIVATE = listOf(ContentKind.PHOTO, ContentKind.VOICE, ContentKind.FILE)
        val KINDS = (PRIVATE + ContentKind.SAVED).toTypedArray()
    }
}
