package com.yet1other.bit.debugtools

import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Review 2026-12-08 (P2, finding 2): Android cuts one log entry at about 4 KB, and the stats with a full Timeline of
 * 300 link steps are about 10 KB. The stats go to the log in chunks that each fit and join back to the whole text.
 */
class DebugToolsStatsTest {
    /** The Android limit is 4 068 bytes for tag + message; keep a margin for the tag and the priority byte. */
    private val maxLogBytes = 4_000

    @Test
    fun aFullTimelineOfLinkStepsIsLoggedInChunksThatFitAndJoinBack() {
        val text = statsText(entries = 300)
        assertTrue(text.length > 9_000, "the synthetic stats are ${text.length} chars, expected about 10 KB")
        val logged = mutableListOf<String>()
        val reported = mutableListOf<String>()
        val tools = DebugTools(NoMessaging, { text }, reported::add, log = logged::add)

        tools.handle("bitmessage://debug/stats?id=r42")

        assertTrue(logged.size > 1, "a 10 KB text needs more than one line")
        logged.forEach { assertTrue(it.encodeToByteArray().size < maxLogBytes, "a line of ${it.length} chars") }
        assertEquals(text, join(logged, "r42"))
        // The iOS path is unchanged: the whole text goes to report in one piece.
        assertEquals(listOf(text), reported)
        // The newest entry, the recovery the device runs measure, is in the last chunk.
        assertTrue(logged.last().endsWith("299999:LinkReady/Central/L75])"))
    }

    @Test
    fun linesAreNumberedOneToNInOrder() {
        val lines = statsLogLines("x", "a".repeat(2_500), chunk = 1_000)
        assertEquals(listOf("stats[x:1/3] ", "stats[x:2/3] ", "stats[x:3/3] "), lines.map { it.take(13) })
        assertEquals(listOf(1_000, 1_000, 500), lines.map { it.substringAfter("] ").length })
    }

    @Test
    fun aShortTextIsOneLine() {
        assertEquals(listOf("stats[-:1/1] mode=Running"), statsLogLines("-", "mode=Running"))
        assertEquals(listOf("stats[-:1/1] "), statsLogLines("-", ""))
    }

    @Test
    fun withoutAnIdTheChunksCarryADash() {
        val logged = mutableListOf<String>()
        DebugTools(NoMessaging, { "mode=Running" }, log = logged::add).handle("bitmessage://debug/stats")
        assertEquals(listOf("stats[-:1/1] mode=Running"), logged)
    }

    @Test
    fun theIdKeepsOnlySafeCharacters() {
        assertEquals("stats[ab-1_c:1/1] t", statsLogLines("a b]-1_c:", "t").single())
        assertEquals("stats[-:1/1] t", statsLogLines("]:/ ", "t").single())
    }

    @Test
    fun spacesAtAChunkEdgeSurviveTheJoin() {
        val text = "a ".repeat(1_500)
        assertEquals(text, join(statsLogLines("s", text), "s"))
    }

    /** What dt.sh does: the parts of one id, in k order. */
    private fun join(lines: List<String>, id: String): String {
        val prefix = "stats[$id:"
        return lines
            .filter { it.startsWith(prefix) }
            .sortedBy { it.removePrefix(prefix).substringBefore('/').toInt() }
            .joinToString("") { it.substringAfter("] ") }
    }

    /** The shape of `AppGraph.diagnostics()` with a Timeline full of P2 link steps, oldest first. */
    private fun statsText(entries: Int): String {
        val phases = listOf("AdvertisementSeen", "ConnectStarted", "GattReady", "LinkReady")
        val timeline =
            (0 until entries)
                .joinToString(", ") { i ->
                    "${100_000 + i * 666 + (i % 3)}:${phases[i % 4]}/${if (i % 2 == 0) "Central" else "Peripheral"}/L${i / 4}"
                }
                .let { it.substringBeforeLast(", ") + ", 299999:LinkReady/Central/L75" }
        return "mode=Running identity=Ready Diagnostics(mesh=MeshCounters(sent=1000, received=1000), " +
            "openDeliveries=0, timeline=[$timeline])"
    }

    private object NoMessaging : Messaging {
        override val nearby: StateFlow<Set<PeerId>> = MutableStateFlow(emptySet())

        override suspend fun sendText(
            chatId: Long,
            text: String,
            replyTo: com.yet1other.bit.messaging.model.MessageId?,
        ) = SendTextResult.NoSuchChat

        override suspend fun sendVoice(
            chatId: Long,
            note: com.yet1other.bit.messaging.model.VoiceNote,
            replyTo: com.yet1other.bit.messaging.model.MessageId?,
        ) = com.yet1other.bit.messaging.model.SendVoiceResult.NoSuchChat

        override suspend fun setReactions(target: com.yet1other.bit.messaging.model.MessageId, emoji: List<String>) =
            com.yet1other.bit.messaging.model.SetReactionsResult.NoSuchMessage

        override val typing = kotlinx.coroutines.flow.MutableStateFlow(emptySet<com.yet1other.bit.transport.PeerId>())

        override suspend fun markReadUpTo(chatId: Long, upTo: com.yet1other.bit.messaging.model.MessageId) = Unit

        override suspend fun setTyping(chatId: Long, typing: Boolean) = Unit

        override suspend fun deleteMessages(
            ids: List<com.yet1other.bit.messaging.model.MessageId>,
            forEveryone: Boolean,
        ) = com.yet1other.bit.messaging.model.DeleteMessagesResult.Committed(0)

        override suspend fun chatWith(peer: PeerId) = 0L
    }
}
