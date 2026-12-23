package com.yet1other.bit.messaging.sim

import com.yet1other.bit.messaging.RuntimeMode
import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** A start while the phone refuses the keys (iOS before the first unlock), then the unlock. */
@OptIn(ExperimentalCoroutinesApi::class)
class LockedStartTest {

    @Test
    fun aRestartWithRefusedKeysRunsNothingAndDeliversAfterTheUnlock() = runTest(timeout = 5.minutes) {
        val air = SimAir(backgroundScope, 7) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 71).also { it.start() }
        val b = SimNode("B", air, this, 72).also { it.start() }
        awaitUntil("a Ready link both ways", maxMs = 60_000) {
            a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
        }
        val self = a.self
        val chat = a.chatWith(b)
        a.kill()
        a.keysRefused = true
        a.start()
        a.runtime.start() // still refused
        runCurrent()
        assertEquals(RuntimeMode.Locked, a.runtime.mode.value)
        assertTrue(a.runtime.nearby.value.isEmpty())

        a.keysRefused = false
        a.runtime.start()
        runCurrent()

        assertEquals(RuntimeMode.Foreground, a.runtime.mode.value)
        assertEquals(self, a.self, "the identity from before, not a new one")
        a.send(chat, "back")
        awaitUntil("delivered after the unlock", maxMs = 120_000) { a.sentStatus()["back"] == "DELIVERED" }
    }
}
