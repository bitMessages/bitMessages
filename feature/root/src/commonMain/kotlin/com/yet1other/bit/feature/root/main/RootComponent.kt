package com.yet1other.bit.feature.root.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.call.group.GroupCallComponent
import com.yet1other.bit.feature.call.live.main.LiveCallComponent
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.wipe.WipeComponent

/**
 * The app's root. It follows the identity: onboarding (C1) until the identity is Ready, then the tabs, which own
 * everything after onboarding (chats, settings and their subpages). C11 Emergency wipe opens in [wipeSlot] over
 * whatever the stack shows: from Settings, from the app shortcut / quick action ([openWipe]), and when the root is made
 * again in a process whose wipe has failed (architecture §3.7). A launch whose resumed wipe fails has no root:
 * `LaunchComponent` shows C11 alone.
 */
interface RootComponent : BackHandlerOwner {
    val stack: Value<ChildStack<*, Child>>

    /** C20 Appearance: System, Light or Dark. */
    val theme: Value<ThemeMode>

    /** C20 Appearance: palette, wallpaper colours, pure black, message text size and chat background. */
    val appearance: Value<Appearance>

    fun onBackClicked()

    /** C11 over the stack, or nothing. */
    val wipeSlot: Value<ChildSlot<*, WipeComponent>>

    /** The call of this phone over the whole app, under C11; empty while there is none. */
    val callSlot: Value<ChildSlot<*, CallChild>>

    /** Opens C11 (Settings > Emergency wipe, the Android app shortcut, the iOS quick action). */
    fun openWipe()

    /**
     * Opens what [link] names in a running app (ADR-057). While the identity is not ready it takes the place of the
     * start link; onboarding drops it. Ignored when the chat does not exist, or once a wipe started. C11 stays on top.
     */
    fun openLink(link: AppLink)

    sealed class Child {
        /**
         * Before the identity is known; [blocked] when the keys cannot be read. [failed]: for another reason than a
         * locked phone, so unlocking it does not help.
         */
        data class Waiting(val blocked: Boolean, val failed: Boolean = false) : Child()

        class Onboarding(val component: OnboardingComponent) : Child()

        class Tab(val component: TabComponent) : Child()
    }

    sealed class CallChild {
        class Private(val component: CallComponent) : CallChild()

        class Group(val component: GroupCallComponent) : CallChild()

        class Live(val component: LiveCallComponent) : CallChild()
    }

    /**
     * [startLink] is what the app was started with (ADR-057): the tabs are made on it once the identity is ready. It
     * shapes only a new root; over a restored one use [openLink].
     */
    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, startLink: AppLink?): RootComponent
    }
}
