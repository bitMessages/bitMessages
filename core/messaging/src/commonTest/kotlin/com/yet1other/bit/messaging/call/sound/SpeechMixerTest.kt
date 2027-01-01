package com.yet1other.bit.messaging.call.sound

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechMixerTest {
    private fun frame(value: Int) = ShortArray(320) { value.toShort() }

    @Test
    fun everybodyHearsTheOthersAndNotThemselves() {
        val mixer = SpeechMixer()
        val people = listOf(frame(1), frame(10), frame(100))
        people.forEach(mixer::add)
        assertEquals(listOf(110, 101, 11), people.map { mixer.without(it)[0].toInt() })
        assertEquals(111, mixer.without(null)[319].toInt())
        mixer.clear()
        assertEquals(0, mixer.without(null)[0].toInt())
    }

    @Test
    fun tooLoudStaysAtTheLoudest() {
        val mixer = SpeechMixer()
        val loud = frame(30_000)
        repeat(3) { mixer.add(loud) }
        assertEquals(Short.MAX_VALUE, mixer.without(loud)[0])
        mixer.clear()
        repeat(3) { mixer.add(frame(-30_000)) }
        assertEquals(Short.MIN_VALUE, mixer.without(null)[0])
    }

    @Test
    fun theLevelOfAFrame() {
        assertEquals(0, SpeechMixer.level(frame(0)))
        assertEquals(1_000, SpeechMixer.level(frame(-1_000)))
        assertEquals(32_768, SpeechMixer.level(frame(-32_768)))
    }
}
