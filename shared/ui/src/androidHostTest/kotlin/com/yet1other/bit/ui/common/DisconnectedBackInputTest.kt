package com.yet1other.bit.ui.common

import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Crash V1B6/crash-a (Pixel 6a, 2026-12-08): a Compose `Popup` (our `DropdownMenu`s) feeds back gestures through an
 * `OnBackInvokedOverlayInput`. An edge swipe first lands outside the menu, so the menu dismisses and the popup removes
 * that input; the platform has already posted `onBackStarted` to the input's callback, and the input then throws "This
 * input is not added to any dispatcher". navigationevent 1.2.0 ignores events sent to a removed input (b/515890298).
 * This test pins that behaviour on the version the app ships, through the common [DirectNavigationEventInput], which
 * runs the same checks as the Android input.
 */
class DisconnectedBackInputTest {

    @Test
    fun back_events_after_the_input_is_removed_are_ignored() {
        var completed = 0
        val dispatcher = NavigationEventDispatcher()
        dispatcher.addHandler(
            object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = true) {
                override fun onBackCompleted() {
                    completed++
                }
            },
        )
        val input = DirectNavigationEventInput()
        dispatcher.addInput(input)
        dispatcher.removeInput(input)

        // The order the platform delivers a late gesture in: progress (BackProgressAnimator), start, then the end.
        input.backProgressed(NavigationEvent())
        input.backStarted(NavigationEvent())
        input.backCancelled()
        input.backCompleted()

        assertEquals(0, completed)
    }

    @Test
    fun back_events_after_the_dispatcher_is_disposed_are_ignored() {
        val dispatcher = NavigationEventDispatcher()
        val input = DirectNavigationEventInput()
        dispatcher.addInput(input)
        dispatcher.dispose() // what PopupLayout.dismiss() does

        input.backProgressed(NavigationEvent())
        input.backStarted(NavigationEvent())
        input.backCompleted()
    }
}
