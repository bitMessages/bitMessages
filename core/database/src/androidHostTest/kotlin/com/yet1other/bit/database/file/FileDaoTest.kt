package com.yet1other.bit.database.file

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.FileOf
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.file.model.FileChange
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileSays
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.NewOffer
import com.yet1other.bit.database.file.model.PeerFileEvent
import com.yet1other.bit.database.file.model.PeerOffer
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/** What may change a file, and what must not: another peer, an old event, an event of another offer. */
class FileDaoTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val daos = DatabaseDaos.create(database, AppDispatchers(io = Dispatchers.Unconfined))
    private val files = daos.files
    private val peer = ByteArray(8) { 1 }
    private val stranger = ByteArray(8) { 2 }
    private val own = id(1)
    private val theirs = id(2)
    private var next = 100
    private var chat = 0L

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun source(nowMs: Long = 10) =
        FileEventSource(nowMs, nowMs + 1_000, { id(next++) }) { _, file, version, says ->
            "$says ${file.offer} $version ${file.next_chunk}".encodeToByteArray()
        }

    /** The id of the offer with [version]. */
    private fun event(version: Int) = id(50 + version)

    private fun file(version: Long = 5, size: Long = 100, sha: Int = 0, expiresAtMs: Long = 1_000) =
        NewFile(
            event(version.toInt()),
            "a.pdf",
            size,
            ByteArray(32) { sha.toByte() },
            ByteArray(32) { version.toByte() },
            10,
            version,
            expiresAtMs,
        )

    private fun at(name: String) = StoredAt(name, ByteArray(32))

    private fun test(block: suspend () -> Unit) = runTest {
        chat = daos.chats.ensurePrivateChat(peer, 1)
        files.offer(NewOutgoing(own, chat, peer, "", 1, 1_000, MessageStatus.SENDING), file(), at("mine")) {
            ByteArray(1)
        }
        assertIs<PeerOffer.Inserted>(offered(file()))
        block()
    }

    private suspend fun offered(file: NewFile, from: ByteArray = peer) =
        files.offered(NewIncoming(theirs, chat, from, 1, 1, 1, "", 0), file, source()) { 1 }

    private suspend fun says(
        says: FileSays,
        about: ByteArray = own,
        version: Long = 1,
        offer: Long = 5,
        chunk: Long = 0,
        from: ByteArray = peer,
        nowMs: Long = 10,
    ) = files.apply(PeerFileEvent(id(next++), about, from, offer, version, says, chunk), source(nowMs))

    private suspend fun state(id: ByteArray) =
        files.file(id)?.let { "${it.state} ${it.withdrawn} ${it.next_chunk} ${it.stored_name}" }

    /** The payload of an entry that is still to go. */
    private fun payload(event: ByteArray): String? =
        driver
            .executeQuery(
                null,
                "SELECT CAST(payload AS TEXT) FROM outbox WHERE state = 'PENDING' AND message_id = ?",
                { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null) },
                1,
            ) {
                bindBytes(0, event)
            }
            .value

    private fun payload(change: FileChange?) = payload(assertNotNull(change?.event).event.eventId)

    private suspend fun left() = files.left().first()

    @Test
    fun onlyThePeerOfTheChatSaysSomethingAboutAFile() = test {
        for (says in FileSays.entries) {
            assertNull(says(says, from = stranger), "$says")
            assertNull(says(says, about = theirs, from = stranger), "$says")
            assertNull(says(says, about = id(9)), "$says of a file nobody has")
        }
        assertEquals("OFFERED 0 0 mine" to "OFFERED 0 0 null", state(own) to state(theirs))
        assertEquals(2 * FileSays.entries.size, daos.messages.pendingAcks(stranger).size, "acked all the same")
    }

    @Test
    fun anOldEventAndOneOfAnotherOfferChangeNothing() = test {
        assertNotNull(says(FileSays.ACCEPT, version = 7, chunk = 3))
        assertEquals("WANTED 0 3 mine", state(own))
        for (version in listOf(7L, 6L, 0L, -1L)) assertNull(says(FileSays.CANCEL, version = version))
        for (offer in listOf(4L, 6L)) assertNull(says(FileSays.CANCEL, version = 8, offer = offer))
        for (chunk in listOf(-1L, 10L, Long.MAX_VALUE)) assertNull(
            says(FileSays.ACCEPT, version = 8, chunk = chunk),
            "a chunk it does not have",
        )
        assertEquals("WANTED 0 3 mine", state(own))
        assertNotNull(says(FileSays.ACCEPT, version = 8, chunk = 9))
        assertNotNull(says(FileSays.CANCEL, version = 9))
        assertEquals("CANCELLED 0 0 mine", state(own))
    }

    @Test
    fun theSenderCannotSayWhatOnlyTheReceiverMay() = test {
        for (says in listOf(FileSays.ACCEPT, FileSays.DECLINE, FileSays.COMPLETE)) assertNull(
            says(says, about = theirs),
            "$says",
        )
        assertNull(files.accept(chat, own, at("x"), room = true, source()), "your own file is not asked for")
        assertNull(files.ask(own, source()))
        assertNull(files.came(own, 5, "mine", matches = true, source()))
        assertEquals("OFFERED 0 0 mine" to "OFFERED 0 0 null", state(own) to state(theirs))
    }

    @Test
    fun aWholeFileIsNotTakenBack() = test {
        assertNotNull(files.accept(chat, theirs, at("s1"), room = true, source()))
        assertNotNull(files.came(theirs, 5, "s1", matches = true, source()))
        assertNull(says(FileSays.CANCEL, about = theirs))
        assertNull(says(FileSays.OVER, about = theirs, version = 2))
        assertNull(files.cancel(chat, theirs, source()))
        assertEquals("COMPLETE 0 0 s1", state(theirs))

        assertNotNull(says(FileSays.COMPLETE))
        assertNull(says(FileSays.CANCEL, version = 2))
        assertNull(files.cancel(chat, own, source()))
        assertEquals("COMPLETE 0 0 mine", state(own))
        assertEquals(emptyList(), files.end(nowMs = 5_000))
    }

    @Test
    fun aNewerEventTakesThePlaceOfTheOneNotAcked() = test {
        val asked = files.accept(chat, theirs, at("s1"), room = true, source(nowMs = 10))
        assertEquals("ACCEPT 5 10 0", payload(asked))
        files.arrived(theirs, 5, "s1", 4)
        val again = files.ask(theirs, source(nowMs = 3)) // the clock went back
        assertEquals("ACCEPT 5 11 4", payload(again))
        assertContentEquals(asked?.event?.event?.eventId, again?.closed?.single())
        val stopped = files.cancel(chat, theirs, source(nowMs = 20))
        assertEquals("CANCEL 5 20 4", payload(stopped))
        assertEquals("CANCELLED 0 0 null", state(theirs))
        assertEquals(listOf("s1"), left())
        assertNull(files.cancel(chat, theirs, source()), "stopped already")
    }

    @Test
    fun aFileOfAnotherChatIsNotTouched() = test {
        val other = daos.chats.ensurePrivateChat(stranger, 1)
        assertNull(files.accept(other, theirs, at("s1"), room = true, source()))
        assertNull(files.cancel(other, theirs, source()))
        assertNull(files.cancel(other, own, source()))
        assertNull(files.offerAgain(other, own, { MessageStatus.SENDING }) { error("not asked") })
    }

    @Test
    fun anOfferWithTheIdOfAnotherMessageChangesNothing() = test {
        assertIs<PeerOffer.Known>(offered(file(version = 5)), "the same")
        assertIs<PeerOffer.Known>(offered(file(version = 4)), "an older one")
        assertIs<PeerOffer.Known>(offered(file(version = 9), from = stranger))
        val mine = files.offered(NewIncoming(own, chat, peer, 1, 1, 1, "", 0), file(version = 9), source()) { 1 }
        assertIs<PeerOffer.Known>(mine, "the id of a file of this phone")
        assertEquals(5L to 5L, files.file(own)?.offer to files.file(theirs)?.offer)
    }

    @Test
    fun aLaterOfferStartsAnewButAWholeFileStays() = test {
        files.accept(chat, theirs, at("s1"), room = true, source())
        files.arrived(theirs, 5, "s1", 4)
        assertIs<PeerOffer.Again>(offered(file(version = 6)))
        assertEquals("OFFERED 0 0 null", state(theirs))
        assertEquals(listOf("s1"), left())
        files.arrived(theirs, 5, "s1", 7)

        files.accept(chat, theirs, at("s2"), room = true, source())
        assertNull(files.came(theirs, 5, "s1", matches = true, source()), "of the first offer")
        assertNull(files.came(theirs, 6, "s1", matches = true, source()), "of an earlier try")
        files.arrived(theirs, 6, "s1", 7)
        files.arrived(theirs, 5, "s2", 7)
        assertEquals("WANTED 0 0 s2", state(theirs))
        assertNotNull(files.came(theirs, 6, "s2", matches = true, source()))

        val whole = assertIs<PeerOffer.Again>(offered(file(version = 7))).change
        assertEquals("COMPLETE 7 10 0", payload(whole))
        assertEquals("COMPLETE 0 0 s2", state(theirs))
    }

    /**
     * Whatever its sender offers under the same message: the user has it, may have opened it, and knows it by its name.
     */
    @Test
    fun aFileThatIsWholeHereNeverChanges() = test {
        files.accept(chat, theirs, at("s1"), room = true, source())
        assertNotNull(files.came(theirs, 5, "s1", matches = true, source()))
        fun shown(file: FileOf?) =
            listOf(file?.name, file?.size, file?.sha256?.toList(), file?.state, file?.stored_name)
        val before = shown(files.file(theirs))

        val renamed = NewFile(event(6), "b.exe", 100, ByteArray(32), ByteArray(32) { 6 }, 10, 6, 1_000)
        assertEquals("COMPLETE 6 10 0", payload(assertIs<PeerOffer.Again>(offered(renamed)).change))
        assertEquals(before, shown(files.file(theirs)))

        assertIs<PeerOffer.Known>(offered(file(version = 7, sha = 3)), "another content")
        assertIs<PeerOffer.Known>(offered(file(version = 8, size = 101)), "another size")
        assertEquals(before, shown(files.file(theirs)))
        assertEquals(emptyList(), left())
        val owed = daos.messages.pendingAcks(peer).map { it.toList() }
        assertTrue(event(7).toList() in owed && event(8).toList() in owed, "acked all the same")
    }

    /** Android 10 and 11 bind 999 values at most. */
    @Test
    fun manyFilesAreForgottenInPortions() = test {
        val names = List(2_100) { "s$it" }
        for (name in names) driver.execute(null, "INSERT INTO file_left(stored_name) VALUES ('$name')", 0)
        val bound = mutableListOf<Int>()
        val counting =
            object : SqlDriver by driver {
                override fun execute(
                    identifier: Int?,
                    sql: String,
                    parameters: Int,
                    binders: (SqlPreparedStatement.() -> Unit)?,
                ): QueryResult<Long> {
                    bound += parameters
                    return driver.execute(identifier, sql, parameters, binders)
                }
            }
        DatabaseDaos.create(AppDatabase(counting), AppDispatchers(io = Dispatchers.Unconfined)).files.forgetLeft(names)
        assertEquals(emptyList(), left())
        assertTrue(bound.max() <= 999, "$bound")
    }

    @Test
    fun anOfferThatEndedIsAnsweredWithItsEndAndAnAskedFileWithoutRoomNamesNoEvent() = test {
        val waiting = assertNotNull(files.accept(chat, theirs, at("s1"), room = false, source()))
        assertNull(waiting.event)
        assertNull(waiting.file.event_id)
        assertEquals(setOf("WANTED"), files.onTheirWay().map { it.state }.toSet())

        assertEquals(2, files.end(nowMs = 1_000).size)
        assertEquals("EXPIRED 1 0 mine" to "EXPIRED 1 0 null", state(own) to state(theirs))
        assertEquals(emptyList(), files.end(nowMs = 1_001), "once")
        assertEquals("OVER 5 10 0", payload(says(FileSays.ACCEPT)))
        assertEquals("EXPIRED 1 0 mine", state(own))
        assertNull(files.accept(chat, theirs, at("s2"), room = true, source()))
        assertNotNull(
            files.offerAgain(chat, own, { MessageStatus.SENDING }) { NewOffer(file(version = 6), ByteArray(1)) },
        )
        assertEquals("OFFERED 0 0 mine", state(own))
        assertNull(files.offerAgain(chat, own, { MessageStatus.SENDING }) { error("it stands") })

        assertNotNull(says(FileSays.ACCEPT, offer = 6))
        files.arrived(own, 5, "mine", 7)
        assertEquals("WANTED 0 0 mine", state(own), "how far the first offer came")
        files.arrived(own, 6, "mine", 7)
        assertEquals("WANTED 0 7 mine", state(own))
    }

    private suspend fun broken() {
        assertNotNull(files.accept(chat, theirs, at("s1"), room = true, source()))
        assertNotNull(files.came(theirs, 5, "s1", matches = false, source()))
    }

    @Test
    fun aBrokenFileIsAskedForAgainOnlyWhileItsOfferStands() = test {
        broken()
        files.end(nowMs = 999)
        assertEquals("BROKEN 0 0 null", state(theirs))
        assertNotNull(files.accept(chat, theirs, at("s2"), room = true, source()))
        assertNotNull(files.came(theirs, 5, "s2", matches = false, source()))

        assertTrue(files.end(nowMs = 1_000).any { it.file.message_id.contentEquals(theirs) })
        assertEquals("BROKEN 1 0 null", state(theirs), "still broken, not expired")
        assertNull(files.accept(chat, theirs, at("s3"), room = true, source()), "with a clock that says it stands")
        assertEquals("BROKEN 1 0 null", state(theirs))
        assertEquals(emptyList(), files.end(nowMs = 1_001), "once")

        offered(file(version = 6, expiresAtMs = 3_000))
        assertNotNull(files.accept(chat, theirs, at("s4"), room = true, source()), "a new offer")
    }

    /** Who asked for it and did not stop it gets the next offer without a tap, however the one before ended. */
    @Test
    fun aLaterOfferKnowsWhetherTheFileWasOnItsWay() = test {
        suspend fun ask() = assertNotNull(files.accept(chat, theirs, at("s${next++}"), room = true, source()))
        val ends =
            listOf<Triple<String, Boolean, suspend () -> Unit>>(
                Triple("still on its way", true) { ask() },
                Triple("its time was over", true) {
                    ask()
                    files.end(nowMs = 50_000)
                },
                Triple("the sender stopped it", true) {
                    ask()
                    says(FileSays.CANCEL, about = theirs, version = 90, offer = version)
                },
                Triple("over at the sender", true) {
                    ask()
                    says(FileSays.OVER, about = theirs, version = 90, offer = version)
                },
                Triple("never asked for since", true) { files.end(nowMs = 50_000) },
                Triple("the user stopped it", false) {
                    ask()
                    assertNotNull(files.cancel(chat, theirs, source()))
                },
                Triple("stopped, and then over", false) {
                    ask()
                    files.cancel(chat, theirs, source())
                    files.end(nowMs = 50_000)
                },
                Triple("declined", false) { assertNotNull(files.cancel(chat, theirs, source())) },
                Triple("blocked", false) {
                    ask()
                    daos.blocks.block(peer, 1)
                    daos.blocks.unblock(peer)
                },
                Triple("asked for once more after a stop", true) {
                    files.cancel(chat, theirs, source())
                    ask()
                },
            )
        offered(file(version = version)).let {
            assertEquals(false, assertIs<PeerOffer.Again>(it).wasComing, "never asked for")
        }
        for ((why, coming, end) in ends) {
            end()
            version++
            assertEquals(coming, assertIs<PeerOffer.Again>(offered(file(version = version))).wasComing, why)
        }
    }

    private var version = 6L

    /** The screen offers what the row says, so a clock set ahead must not make the button do nothing. */
    @Test
    fun askingGoesByTheRowAndNotByTheClock() = test {
        broken()
        assertNotNull(files.accept(chat, theirs, at("s2"), room = true, source(nowMs = 5_000)))
        assertEquals("WANTED 0 0 s2", state(theirs))
        files.end(nowMs = 5_000)
        assertEquals("EXPIRED 1 0 null", state(theirs))
    }

    /** Of an own file: what its ack names is the offer, and the status is the message's. */
    @Test
    fun onlyTheAckOfThePresentOfferIsOne() = test {
        val messages = daos.messages
        suspend fun status() = database.messageQueries.ownMessage(own, chat).executeAsOne().status
        assertEquals(
            listOf(event(5).toList() to "SENDING"),
            messages.openOutbox().map { it.message_id.toList() to it.status },
        )
        assertContentEquals(event(5), messages.expireOwn(1_000).single())
        files.end(nowMs = 1_000)
        assertEquals("FAILED", status())
        val again =
            files.offerAgain(chat, own, { MessageStatus.SENDING }) {
                NewOffer(file(version = 6, expiresAtMs = 3_000), byteArrayOf(6))
            }
        assertEquals(emptyList(), assertNotNull(again).closed, "delivery dropped it when it expired")

        messages.markInFlight(event(5))
        messages.markSent(event(5))
        messages.markDelivered(event(5), 2_000)
        messages.markDelivered(own, 2_000)
        assertEquals("SENDING", status())
        assertEquals(listOf(event(6).toList()), messages.openOutbox().map { it.message_id.toList() })

        messages.markSent(event(6))
        assertEquals("SENT", status())
        messages.markPending(event(6), MessageStatus.QUEUED)
        assertEquals("QUEUED", status())
        // The peer had the first offer, and may not have this one.
        messages.applyPeerRead(peer, own, 2_001)
        assertEquals("QUEUED", status())
        messages.markDelivered(event(6), 2_002)
        assertEquals("READ", status())
        assertEquals(emptyList(), messages.openOutbox())
    }

    /** The peer stopped a file whose offer it never acked: the first offer must not go any more. */
    @Test
    fun anOfferStillOpenEndsWithTheNextOne() = test {
        assertNotNull(says(FileSays.DECLINE))
        val again =
            files.offerAgain(chat, own, { MessageStatus.SENDING }) { NewOffer(file(version = 6), byteArrayOf(6)) }
        assertContentEquals(event(5), assertNotNull(again).closed.single())
        assertEquals(listOf(event(6).toList()), daos.messages.openOutbox().map { it.message_id.toList() })
        assertContentEquals(event(6), assertNotNull(files.cancel(chat, own, source())).closed.single())
    }

    @Test
    fun thePeerIsOwedTheAckOfItsOffer() = test {
        assertIs<PeerOffer.Again>(offered(file(version = 6)))
        assertIs<PeerOffer.Known>(offered(file(version = 5)))
        assertEquals(
            setOf(event(5).toList(), event(6).toList()),
            daos.messages.pendingAcks(peer).map { it.toList() }.toSet(),
        )
        assertNull(files.file(theirs)?.offer_event, "its ids are its own")
    }

    @Test
    fun deletingAFileTellsThePeerAndClosesWhatWasSaidBefore() = test {
        val asked = assertNotNull(files.accept(chat, theirs, at("s1"), room = true, source())?.event).event
        val result =
            assertIs<DeleteResult.Committed>(daos.messages.deleteOnThisPhone(listOf(own, theirs), 10, source()))

        assertEquals(listOf("OVER 5 10 0", "CANCEL 5 11 0"), result.fileEvents.map { payload(it.eventId) })
        assertEquals(setOf(event(5).toList(), asked.eventId.toList()), result.cancelled.map { it.toList() }.toSet())
        val open = database.outboxQueries.openEntries().executeAsList().map { it.message_id.toList() }.toSet()
        assertEquals(result.fileEvents.map { it.eventId.toList() }.toSet(), open)
        assertEquals(listOf("mine", "s1"), left())
    }

    @Test
    fun deletingAFileNobodyWaitsForSaysNothing() = test {
        files.end(nowMs = 1_000)
        val result =
            assertIs<DeleteResult.Committed>(daos.messages.deleteOnThisPhone(listOf(own, theirs), 10, source()))
        assertEquals(emptyList(), result.fileEvents)
    }
}
