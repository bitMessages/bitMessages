package com.yet1other.bit.ui.screens.chat.component

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class BelowComposerTest {

    private fun height(keyboard: Int, window: Int = 900) =
        emojiPanelHeight(keyboard = keyboard, navigation = 48, window = window, min = 240, default = 280)

    @Test
    fun theSectionIsAsHighAsTheKeyboardWithTheNavigationBarCountedOnce() {
        assertEquals(350, height(keyboard = 350))
        assertEquals(328, height(keyboard = 0), "the default and the bar, before a keyboard has shown")
        assertEquals(288, height(keyboard = 60), "a hardware keyboard's toolbar is no measure")
    }

    @Test
    fun inLandscapeItTakesHalfTheWindowAtMost() {
        assertEquals(180, height(keyboard = 220, window = 360))
        assertEquals(180, height(keyboard = 0, window = 360))
    }

    @Test
    fun theRoomStaysWhileTheKeyboardReplacesTheSection() {
        val state = BelowComposerState()
        assertEquals(48, state.room(open = null, insets = 48))

        state.onOpen(350)
        assertEquals(350, state.room(open = 350, insets = 48))
        assertEquals(380, state.room(open = 350, insets = 380), "the keyboard is still on its way down")

        state.awaitKeyboard()
        assertEquals(350, state.room(open = null, insets = 48), "closed, and the keyboard has not come up yet")
        assertEquals(350, state.room(open = null, insets = 200))
        assertEquals(350, state.room(open = null, insets = 350))
    }

    @Test
    fun backGivesTheRoomUpAtOnce() {
        val state = BelowComposerState()
        state.onOpen(350)
        assertEquals(48, state.room(open = null, insets = 48))
    }

    @Test
    fun theWaitEndsWhenTheKeyboardCoversTheRoom() = runTest {
        keyboardSettled(
            flow {
                emit(0)
                for (step in 1..5) {
                    delay(50)
                    emit(step * 70)
                }
                delay(10_000)
            },
            wanted = 350,
        )
        assertEquals(250, currentTime)
    }

    @Test
    fun theWaitEndsForALowerKeyboardAndForNone() = runTest {
        keyboardSettled(
            flow {
                emit(0)
                delay(100)
                emit(200)
                delay(10_000)
            },
            wanted = 350,
        )
        assertEquals(250, currentTime, "150 ms after it stopped at 200")

        keyboardSettled(MutableStateFlow(48), wanted = 350)
        assertEquals(950, currentTime, "a hardware keyboard: nothing comes up")
    }
}
