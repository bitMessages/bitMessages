package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/** A private chat names the peer by the nickname of its newest announce, on two phones running the real stack. */
@OptIn(ExperimentalCoroutinesApi::class)
class PeerNicknameSimTest {

    private fun TestScope.pair(seed: Long): kotlin.Pair<SimNode, SimNode> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = SimNode("Alex", air, this, seed * 31 + 1).also { it.start() }
        val b = SimNode("Sam", air, this, seed * 31 + 2).also { it.start() }
        return a to b
    }

    @Test
    fun theChatOfAPeerMetOnTheAirShowsItsNickname() = runTest(timeout = 5.minutes) {
        val (a, b) = pair(seed = 41)

        // Neither opens a chat: the session makes the rows, after the announce was heard.
        awaitUntil("both chats named", maxMs = 120_000) { a.nicknameOf(b) == "Sam" && b.nicknameOf(a) == "Alex" }
    }

    @Test
    fun aChatOpenedBeforeAnyAnnounceGetsTheNickname() = runTest(timeout = 5.minutes) {
        val (a, b) = pair(seed = 42)
        a.chatWith(b)

        awaitUntil("A names B", maxMs = 120_000) { a.nicknameOf(b) == "Sam" }
    }

    @Test
    fun aRenameReachesThePeersChat() = runTest(timeout = 5.minutes) {
        val (a, b) = pair(seed = 43)
        awaitUntil("A names B", maxMs = 120_000) { a.nicknameOf(b) == "Sam" }

        b.rename("Samuel")

        awaitUntil("A shows the new name", maxMs = 120_000) { a.nicknameOf(b) == "Samuel" }
    }
}
