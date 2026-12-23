package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeRight
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent.WipeCountdown
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_fab
import com.yet1other.bit.resources.home_title_label
import com.yet1other.bit.resources.home_wipe_body
import com.yet1other.bit.resources.home_wipe_body_keep_saved
import com.yet1other.bit.resources.home_wipe_cancel_label
import com.yet1other.bit.resources.home_wipe_stopped
import com.yet1other.bit.resources.home_wipe_stopped_left
import com.yet1other.bit.resources.wipe_covered
import com.yet1other.bit.ui.common.LocalTouchCover
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

/** The countdown to the wipe from the bitMessages title (ADR-039, amendment of 2026-12-22): the press and the snackbar. */
@OptIn(ExperimentalTestApi::class)
class TitleWipeTest {

    private val calls = mutableListOf<String>()
    private var ticks = 0
    private var covered = false
    private var focused by mutableStateOf(true)

    private val preview = PreviewChatsComponent(PreviewChatsComponent.State.Normal)

    private val chats = object : ChatsComponent by preview {
        override fun onTitleLongPressed() {
            calls += "start"
            preview.onTitleLongPressed()
        }

        override fun onWipeCancelled() {
            calls += "cancel"
            preview.onWipeCancelled()
        }

        override fun onWindowFocusLost() {
            calls += "focus lost"
            preview.onWindowFocusLost()
        }
    }

    @Test
    fun aPressOfHalfASecondStartsTheCountdownAndTheFingerMayLift() = runChats {
        title.performTouchInput { down(center) }
        mainClock.advanceTimeBy(400)
        assertEquals(emptyList(), calls)
        mainClock.advanceTimeBy(200)
        assertEquals(listOf("start"), calls)

        title.performTouchInput { up() }
        waitForIdle()
        assertEquals(listOf("start"), calls)
        cancel.assertIsDisplayed()
    }

    @Test
    fun aTapStartsNothing() = runChats {
        title.performClick()
        mainClock.advanceTimeBy(1_000)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun aFingerThatLeavesTheTitleStartsNothing() = runChats {
        title.performTouchInput { down(center) }
        title.performTouchInput { moveBy(Offset(0f, 300f)) }
        mainClock.advanceTimeBy(1_000)
        title.performTouchInput { up() }
        assertEquals(emptyList(), calls)
    }

    @Test
    fun aPressThroughAnotherWindowStartsNothingAndSaysWhy() = runChats {
        covered = true
        title.performTouchInput { down(center) }
        mainClock.advanceTimeBy(1_000)
        // The window goes while the finger stays: that press began under it and does not count.
        covered = false
        title.performTouchInput { moveBy(Offset(1f, 0f)) }
        mainClock.advanceTimeBy(1_000)
        assertEquals(emptyList(), calls)
        onNodeWithText(words(Res.string.wipe_covered)).assertIsDisplayed()
        title.performTouchInput { up() }

        title.performTouchInput { down(center) }
        mainClock.advanceTimeBy(600)
        title.performTouchInput { up() }
        assertEquals(listOf("start"), calls)
    }

    @Test
    fun aWindowThatComesOverThePressStopsIt() = runChats {
        title.performTouchInput { down(center) }
        mainClock.advanceTimeBy(300)
        covered = true
        title.performTouchInput { moveBy(Offset(1f, 0f)) }
        mainClock.advanceTimeBy(1_000)
        title.performTouchInput { up() }
        assertEquals(emptyList(), calls)
    }

    @Test
    fun aScreenReaderHasThePressAsAnAction() = runChats {
        title.performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf("start"), calls)
    }

    @Test
    fun cancelStopsItAndTheNoticeGoesByItself() = runChats {
        count(4)
        cancel.performClick()
        waitForIdle()
        assertEquals(listOf("cancel"), calls)
        cancel.assertDoesNotExist()
        onNodeWithText(words(Res.string.home_wipe_stopped)).assertIsDisplayed()

        mainClock.advanceTimeBy(5_000)
        waitForIdle()
        onNodeWithText(words(Res.string.home_wipe_stopped)).assertDoesNotExist()
    }

    @Test
    fun aSwipeOnTheSnackbarIsACancel() = runChats {
        count(4)
        onNodeWithText(words(Res.string.home_wipe_body)).performTouchInput { swipeRight() }
        waitForIdle()
        assertEquals("cancel", calls.first())
        cancel.assertDoesNotExist()
    }

    @Test
    fun everySecondTicksOnceAndTheNewButtonIsAwayMeanwhile() = runChats {
        val fab = words(Res.string.home_fab)
        onNodeWithContentDescription(fab).assertIsDisplayed()
        for (second in 5 downTo 1) count(second)
        assertEquals(5, ticks)
        onNodeWithContentDescription(fab).assertDoesNotExist()

        preview.countdown.value = WipeCountdown.Hidden
        waitForIdle()
        assertEquals(5, ticks)
        cancel.assertDoesNotExist()
        onNodeWithContentDescription(fab).assertIsDisplayed()
    }

    @Test
    fun withSavedMessagesKeptTheTextDoesNotSayThatEverythingGoes() = runChats {
        preview.countdown.value = WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = true)
        waitForIdle()
        onNodeWithText(words(Res.string.home_wipe_body_keep_saved)).assertIsDisplayed()
        onNodeWithText(words(Res.string.home_wipe_body)).assertDoesNotExist()
    }

    @Test
    fun aCountdownThatStoppedWithTheScreenSaysSo() = runChats {
        preview.countdown.value = WipeCountdown.Stopped(leftScreen = true)
        waitForIdle()
        onNodeWithText(words(Res.string.home_wipe_stopped_left)).assertIsDisplayed()
    }

    /** The shade over the app: the notice waits under it for as long as it is there. */
    @Test
    fun theCountdownStopsWhenTheWindowLosesFocusAndTheNoticeWaitsForTheUser() = runChats {
        count(4)
        focused = false
        waitForIdle()
        assertEquals(listOf("focus lost"), calls)
        cancel.assertDoesNotExist()
        mainClock.advanceTimeBy(30_000)
        onNodeWithText(words(Res.string.home_wipe_stopped_left)).assertIsDisplayed()

        focused = true
        mainClock.advanceTimeBy(5_000)
        waitForIdle()
        onNodeWithText(words(Res.string.home_wipe_stopped_left)).assertDoesNotExist()
    }

    @Test
    fun focusLostAndBackAtOnceDoesNotGoOnWithTheCountdown() = runChats {
        count(4)
        focused = false
        waitForIdle()
        focused = true
        waitForIdle()
        assertEquals(listOf("focus lost"), calls)
        cancel.assertDoesNotExist()
        onNodeWithText(words(Res.string.home_wipe_stopped_left)).assertIsDisplayed()
    }

    @Test
    fun focusLostWithNoCountdownSaysNothing() = runChats {
        focused = false
        waitForIdle()
        onNodeWithText(words(Res.string.home_wipe_stopped_left)).assertDoesNotExist()
    }

    /** After a rotation the new window gets its focus a moment later: the countdown goes on meanwhile. */
    @Test
    fun aWindowThatHasNoFocusYetStopsNothing() {
        focused = false
        runChats {
            count(4)
            focused = true
            waitForIdle()
            assertEquals(emptyList(), calls)
            cancel.assertIsDisplayed()
        }
    }

    /** The selection's bar stands where the title was, but the way to stop the countdown stays. */
    @Test
    fun aSelectionTakesTheTitleAwayAndLeavesCancel() = runChats {
        count(4)
        chats.onChatLongClicked(ChatId(4))
        waitForIdle()
        title.assertDoesNotExist()
        cancel.assertIsDisplayed()
    }

    private fun runChats(test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks++
            }
        }
        setContent {
            AppTheme(darkTheme = false) {
                val shown = LocalWindowInfo.current
                val window = remember(shown) {
                    object : WindowInfo by shown {
                        override val isWindowFocused get() = focused
                    }
                }
                CompositionLocalProvider(
                    LocalTouchCover provides { covered },
                    LocalHapticFeedback provides haptics,
                    LocalWindowInfo provides window,
                ) {
                    ChatsContent(chats)
                }
            }
        }
        waitForIdle()
        test()
    }

    private fun ComposeUiTest.count(second: Int) {
        preview.countdown.value = WipeCountdown.Running(secondsLeft = second, seconds = 5, keepsSaved = false)
        waitForIdle()
    }

    private val ComposeUiTest.title get() = onNodeWithContentDescription(words(Res.string.home_title_label))

    private val ComposeUiTest.cancel get() = onNodeWithContentDescription(words(Res.string.home_wipe_cancel_label))

    private fun words(resource: StringResource): String = runBlocking { getString(resource) }
}
