package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmojiPlaybackTest {

    private fun playing(playback: EmojiPlayback) = playback.emoji.indices.filter(playback::isPlaying)

    @Test
    fun onlyEmojiWithABundledAnimationCanBePlayed() {
        val playback = EmojiPlayback(listOf("🔥", "🥨", "❤️"), reduceMotion = false)

        assertEquals(listOf(true, false, true), playback.emoji.indices.map(playback::canPlay))
        assertEquals(listOf(0, 2), playback.playableOnce())
    }

    @Test
    fun aTapPlaysThatEmojiAloneAndNeverOpensTheMenu() {
        val playback = EmojiPlayback(listOf("🔥", "🥨", "🔥"), reduceMotion = false)
        assertEquals(emptyList(), playing(playback), "several emoji wait for a tap")

        assertFalse(playback.onTap(2))
        assertEquals(listOf(2), playing(playback))

        assertFalse(playback.onTap(1), "no animation: the tap does nothing")
        assertEquals(listOf(2), playing(playback))

        assertTrue(playback.onTap(null), "beside the emoji, on the time: the message's own tap")
    }

    @Test
    fun aTapWhileItPlaysDoesNotAddAnotherPlay() {
        val playback = EmojiPlayback(listOf("🔥", "😂"), reduceMotion = false)
        playback.onTap(0)
        playback.onTap(0)

        playback.onFinished(0)
        assertEquals(emptyList(), playing(playback), "one play, then the still emoji")

        playback.onTap(0)
        assertEquals(listOf(0), playing(playback), "it can be played again")
    }

    @Test
    fun aSingleEmojiPlaysOnceWhenItAppears() {
        val playback = EmojiPlayback(listOf("🔥"), reduceMotion = false)
        assertEquals(listOf(0), playing(playback))
        playback.onFinished(0)
        assertEquals(emptyList(), playing(playback))

        assertEquals(emptyList(), playing(EmojiPlayback(listOf("🥨"), reduceMotion = false)))
    }

    @Test
    fun nothingPlaysUnderReduceMotion() {
        val playback = EmojiPlayback(listOf("🔥"), reduceMotion = true)
        assertEquals(emptyList(), playing(playback))
        assertFalse(playback.onTap(0))
        assertEquals(emptyList(), playing(playback))
        assertEquals(emptyList(), playback.playableOnce(), "screen readers get no action either")
    }

    @Test
    fun screenReadersGetTheSameEmojiOnce() =
        assertEquals(listOf(0, 1), EmojiPlayback(listOf("🔥", "😂", "🔥"), reduceMotion = false).playableOnce())

    @Test
    fun theTouchFindsItsEmoji() {
        val bounds = listOf(Rect(0f, 0f, 10f, 10f), null, Rect(20f, 0f, 30f, 10f))
        assertEquals(0, indexAt(bounds, Offset(5f, 5f)))
        assertEquals(2, indexAt(bounds, Offset(25f, 5f)))
        assertNull(indexAt(bounds, Offset(15f, 5f)))
        assertNull(indexAt(bounds, Offset(5f, 20f)))
    }
}
