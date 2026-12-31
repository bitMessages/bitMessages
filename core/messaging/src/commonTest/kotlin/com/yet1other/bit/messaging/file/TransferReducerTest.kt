package com.yet1other.bit.messaging.file

import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.messaging.file.model.FileJob
import com.yet1other.bit.messaging.file.model.TransferCounters
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What [com.yet1other.bit.messaging.sim.FileTransferSimTest] does not show: lost, late and wrong events, and the
 * arithmetic of the credit.
 */
class TransferReducerTest {
    private val peer = PeerId(1)
    private val link = LinkId(1)
    private val next = LinkId(2)
    private val reducer = TransferReducer()
    private var state = TransferState()
    private var now = 1_000L

    /** 40 chunks, the last one of 100 bytes. */
    private fun job(n: Int = 1, offer: Long = 1, from: Long = 0) =
        FileJob(
            MessageId.of(ByteArray(16) { n.toByte() }),
            peer,
            offer,
            ByteArray(32) { n.toByte() },
            1_024,
            StoredFile("f$n", ByteArray(32), 39 * 1_024L + 100),
            from,
        )

    private fun on(event: TransferEvent): List<TransferEffect> =
        reducer.reduce(state, event).also { state = it.state }.effects

    private fun up(link: LinkId?) = on(TransferEvent.Links(listOfNotNull(link?.let { peer to it }).toMap(), now))

    private fun came(index: Long, job: FileJob = job(), size: Int = 1_024, on: LinkId = link) =
        on(TransferEvent.Came(on, job, index, ByteArray(size), size + 29, now))

    private fun List<TransferEffect>.granted() = filterIsInstance<TransferEffect.Grant>().sumOf { it.bytes }

    private fun List<TransferEffect>.asks() = count { it is TransferEffect.Ask }

    private fun List<TransferEffect>.fills() = filterIsInstance<TransferEffect.Fill>().map { it.from }

    /** Asked for with the link there: the user has just tapped. */
    private fun receiving(job: FileJob = job()): List<TransferEffect> {
        up(link)
        on(TransferEvent.Receive(job))
        return on(TransferEvent.Opened(job, 0, now))
    }

    @Test
    fun whatIsOnTheDiskIsGrantedAgainAndNoMore() {
        val start = receiving()
        assertEquals(16_384 to 0, start.granted() to start.asks())
        for (index in 0L..8) assertEquals(0, came(index).granted(), "not on the disk")
        assertEquals(8 * 1_053, on(TransferEvent.Kept(job(), 8 * 1_024, now)).granted())
        assertEquals(1, state.receiving.single().held.size)
    }

    @Test
    fun theRowIsWrittenEach16KiB() {
        receiving()
        val stored =
            (0L..38)
                .flatMap { index ->
                    came(index)
                    if (index % 8 == 7L) on(TransferEvent.Kept(job(), (index + 1) * 1_024, now)) else emptyList()
                }
                .filterIsInstance<TransferEffect.Store>()
                .map { it.nextChunk }
        assertEquals(listOf(16L, 32L), stored)
        came(39, size = 100)
        assertEquals(1, on(TransferEvent.Kept(job(), job().stored.size, now)).count { it is TransferEffect.Check })
        assertEquals(0, on(TransferEvent.Tick(now + 60_000)).asks(), "it is whole")
    }

    @Test
    fun aGapIsAskedForOnceAndTheFramesAfterItAreGrantedAgain() {
        receiving()
        came(0)
        val gap = came(2)
        assertEquals(1 to 1_053, gap.asks() to gap.granted())
        assertEquals(
            TransferEffect.Store(state.receiving.single().job, 1),
            gap.first { it is TransferEffect.Store },
            "the accept reads it",
        )
        assertEquals(0, came(3).asks())
        assertEquals(TransferCounters(gaps = 2), state.counters)
        came(1)
        assertEquals(1, came(3).asks(), "another one")
    }

    @Test
    fun aRepeatedAWrongOrAStrangeChunkChangesNothing() {
        receiving()
        came(0)
        for (effects in listOf(came(0), came(1, size = 1_023), came(1, job(2)), came(1, job(offer = 2)))) {
            assertEquals(listOf<TransferEffect>(TransferEffect.Grant(link, effects.granted())), effects)
        }
        assertEquals(TransferCounters(repeated = 1, malformed = 1, unwanted = 2), state.counters)
        assertEquals(1, state.receiving.single().next)
    }

    /** Else a sender that does not stop would be fed for ever. */
    @Test
    fun whileNothingIsToComeNothingIsGranted() {
        receiving()
        came(0)
        assertEquals(0, on(TransferEvent.Stop(job().id, now)).granted())
        assertEquals(0, came(1).granted())
        on(TransferEvent.Receive(job(2)))
        assertEquals(2 * 1_053, on(TransferEvent.Opened(job(2), 0, now)).granted(), "both are owed to the next file")
    }

    @Test
    fun aFullDiskIsTriedAgainAndThenAsksFromWhatItHas() {
        receiving()
        for (index in 0L..9) came(index)
        assertEquals(0, on(TransferEvent.NotKept(job(), now)).granted())
        assertEquals(0, on(TransferEvent.Tick(now + 59_000)).size)
        assertTrue(on(TransferEvent.Tick(now + 60_000)).single() is TransferEffect.Open)
        val again = on(TransferEvent.Opened(job(), 8 * 1_024, now + 60_000))
        assertEquals(1 to 10 * 1_053, again.asks() to again.granted())
        assertEquals(8, state.receiving.single().next)
    }

    /**
     * The bytes of lost frames never come back by themselves, and nobody can tell them from bytes that did not go yet.
     */
    @Test
    fun eachSilenceGrantsAWindowHoweverOftenThereWasOne() {
        receiving()
        val granted = List(40) { on(TransferEvent.Tick(now + (it + 1) * TransferReducer.MAX_SILENCE_MS)) }
        assertTrue(granted.all { it.asks() == 1 && it.granted() == 16_384 })
    }

    /** So a sender may have a lot to send at once: what waits for a slow disk has a bound of its own. */
    @Test
    fun moreThanTheDiskCanTakeIsDroppedAndAskedForLater() {
        val file =
            FileJob(
                MessageId.of(ByteArray(16)),
                peer,
                1,
                ByteArray(32),
                1_024,
                StoredFile("big", ByteArray(32), 1_000_000),
                0,
            )
        receiving(file)
        val most = TransferReducer.MAX_WAITING_CHUNKS.toLong()
        for (index in 0 until most) assertEquals(1, came(index, file).count { it is TransferEffect.Write })
        assertEquals(1_053, came(most, file).single().let { listOf(it).granted() })
        assertEquals(1 to most, state.counters.overrun.toInt() to state.receiving.single().next)
        on(TransferEvent.Kept(file, most * 1_024, now))
        now += TransferReducer.SILENCE_MS
        assertEquals(1, on(TransferEvent.Tick(now)).asks())
        assertEquals(1, came(most, file).count { it is TransferEffect.Write })
    }

    @Test
    fun theDistanceOfTheAsksGrowsAndAChunkMakesItShort() {
        receiving()
        fun asked(from: Long) =
            (1L..200).filter {
                now = from + it * 1_000
                on(TransferEvent.Tick(now)).asks() == 1
            }
        assertEquals(listOf(10L, 30, 70, 150), asked(now))
        came(0)
        assertEquals(10L, asked(now).first())
    }

    @Test
    fun aNewLinkIsAskedAndGrantedAnewAndOldFramesAreNotPaidForOnIt() {
        receiving()
        for (index in 0L..3) came(index)
        val again = up(next)
        assertEquals(1 to 16_384, again.asks() to again.granted())
        for (index in 4L..6) assertEquals(0, came(index, on = link).granted(), "late, of the old link")
        came(7, on = next)
        assertEquals(1_053, on(TransferEvent.Kept(job(), 8 * 1_024, now)).granted())
    }

    @Test
    fun aFileAskedForWithoutALinkIsAskedForAgainWhenThereIsOne() {
        on(TransferEvent.Receive(job()))
        assertEquals(0, on(TransferEvent.Opened(job(), 0, now)).size)
        assertEquals(1, up(link).asks())
        assertEquals(0, up(link).size)
    }

    /** The row was behind or ahead of the disk when the peer was asked. */
    @Test
    fun aFileThatGoesOnElsewhereThanThePeerWasToldIsAskedForAgain() {
        up(link)
        on(TransferEvent.Receive(job(from = 6)))
        assertEquals(1, on(TransferEvent.Opened(job(from = 6), 0, now)).asks())
        on(TransferEvent.Receive(job(2, from = 8)))
        assertEquals(0, on(TransferEvent.Opened(job(2, from = 8), 8 * 1_024, now)).asks())
    }

    @Test
    fun theSenderGoesOnOnlyWhenItIsAskedOnTheNewLink() {
        up(link)
        assertEquals(listOf(0L), on(TransferEvent.Send(job())).fills())
        on(TransferEvent.Filled(link, job().id, 0, 4))
        up(null)
        assertEquals(emptyList(), up(next).fills())
        assertEquals(emptyList(), on(TransferEvent.Tick(now + 60_000)).fills())
        assertEquals(listOf(2L), on(TransferEvent.Send(job(from = 2))).fills())
    }

    /** What the queue still has of the time before the accept says nothing about the new place. */
    @Test
    fun wordsOfAFormerRunDoNotMoveTheSender() {
        up(link)
        on(TransferEvent.Send(job()))
        assertEquals(emptyList(), on(TransferEvent.Send(job(from = 20))).fills(), "the queue is being filled")
        assertEquals(listOf(20L), on(TransferEvent.Filled(link, job().id, 0, 4)).fills())
        on(TransferEvent.Gone(link, job().id, 0, 3, now))
        assertEquals(20L to 20L, state.sending.single().let { it.next to it.gone })
        on(TransferEvent.Filled(link, job().id, 1, 24))
        on(TransferEvent.Gone(link, job().id, 1, 20, now))
        assertEquals(24L to 21L, state.sending.single().let { it.next to it.gone })
    }

    @Test
    fun aFileThatStandsStillLetsTheNextOneGo() {
        up(link)
        on(TransferEvent.Send(job()))
        on(TransferEvent.Filled(link, job().id, 0, 4))
        on(TransferEvent.Send(job(2)))
        on(TransferEvent.Filled(link, job().id, 0, 4))
        fun turnAt(ms: Long) =
            on(TransferEvent.Tick(now + ms)).filterIsInstance<TransferEffect.Fill>().map { it.job.id }
        assertEquals(emptyList(), turnAt(1_000) + turnAt(10_000))
        assertEquals(listOf(job(2).id), turnAt(11_000))
    }
}
