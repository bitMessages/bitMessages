package com.yet1other.bit.audio

import com.yet1other.bit.audio.wav.Wav
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AVAudioPlayer with the audio session counted instead of taken: on the simulator in CI and on a Mac. */
class NativeAudioPlayerTest {

    private val file = Path(SystemTemporaryDirectory, "native-player-test.wav")
    private val events = mutableListOf<String>()
    private val player = NativeAudioPlayer(AudioHold(onTake = { events += "take"; true }, onGiveBack = { events += "give back" }))

    @AfterTest
    fun cleanUp() {
        player.stop()
        SystemFileSystem.delete(file, mustExist = false)
    }

    @Test
    fun seekingANoteThatPlaysKeepsTheSessionUntilItStops() {
        val tone = ShortArray(16_000 * 3) { (8_000 * sin(2 * PI * 440 * it / 16_000)).toInt().toShort() }
        SystemFileSystem.sink(file).buffered().use { it.write(Wav.of(tone, 16_000)) }

        assertTrue(player.play(file.toString(), 0))
        assertTrue(player.play(file.toString(), 1_000), "a seek")
        assertTrue(player.play(file.toString(), 2_000), "another seek")
        assertEquals(listOf("take", "take", "take"), events, "nothing given back between the plays")

        player.stop()
        assertEquals("give back", events.last())
        assertEquals(1, events.count { it == "give back" })
    }
}
