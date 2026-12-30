package com.yet1other.bit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.fail

/** A launch while iOS keeps the files closed: nothing is made, nothing is lost, and one unlock is enough. */
class UnlockGateTest {

    private class App {
        val calls = mutableListOf<String>()
    }

    private var locked = true
    private var made = 0

    @Test
    fun aLockedLaunchMakesNothing() {
        val gate = UnlockGate<App>({ locked }) { fail("nothing may touch the keys or the database while locked") }

        gate.whenOpen { fail("there is no app yet") }
        gate.open()
        gate.open()

        assertNull(gate.app.value)
    }

    @Test
    fun theUnlockMakesTheAppAndHandsOverWhatWaitedInOrder() {
        val gate = UnlockGate({ locked }) { App().also { made++ } }
        gate.whenOpen { it.calls += "state" }
        gate.whenOpen { it.calls += "start" }
        gate.open()
        gate.whenOpen { it.calls += "link" }

        locked = false
        gate.open()

        assertEquals(listOf("state", "start", "link"), gate.app.value?.calls?.toList())
    }

    @Test
    fun anUnlockedLaunchMakesTheAppAtOnce() {
        locked = false
        val gate = UnlockGate({ locked }) { App().also { made++ } }

        gate.open()
        gate.whenOpen { it.calls += "link" }

        assertEquals(listOf("link"), gate.app.value?.calls?.toList())
    }

    /** iOS reports every unlock, and the phone is locked again many times while the app runs. */
    @Test
    fun laterLocksAndUnlocksKeepTheSameApp() {
        locked = false
        var asked = 0
        val gate =
            UnlockGate({
                asked++
                locked
            }) {
                App().also { made++ }
            }
        gate.whenOpen { it.calls += "start" }
        gate.open()
        val app = gate.app.value

        locked = true
        gate.open()
        locked = false
        gate.open()

        assertSame(app, gate.app.value)
        assertEquals(1, made)
        assertEquals(1, asked, "the file is not probed once the database may be open")
        assertEquals(listOf("start"), app?.calls?.toList())
    }
}
