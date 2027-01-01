package com.yet1other.bit.ui.screens.root.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.experimental.stack.ChildStack as AnimatedChildStack
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.stack.animation.isExit
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.ChildStack
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.root.main.RootComponent.Child
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.waiting_blocked
import com.yet1other.bit.resources.waiting_failed
import com.yet1other.bit.ui.common.rememberCupertinoTransition
import com.yet1other.bit.ui.common.rememberPageBackHandler
import com.yet1other.bit.ui.common.shown
import com.yet1other.bit.ui.screens.call.overlay.CallOverlay
import com.yet1other.bit.ui.screens.onboarding.OnboardingContent
import com.yet1other.bit.ui.screens.tab.main.MainTabContent
import com.yet1other.bit.ui.screens.wipe.WipeContent
import org.jetbrains.compose.resources.stringResource

@Composable
fun RootContent(component: RootComponent, modifier: Modifier = Modifier) {
    val childStack by component.stack.subscribeAsState()
    val wipeSlot by component.wipeSlot.subscribeAsState()
    val callSlot by component.callSlot.subscribeAsState()

    // A sheet, a dialog and a menu are windows of their own over this one, so nothing drawn here can cover them. While
    // C11 or the page of a call is open the stack is not there at all; what it would save over a rotation (places in
    // lists, fields) comes back with it.
    val saved = rememberSaveableStateHolder()
    Box(modifier.fillMaxSize()) {
        when (val wipe = wipeSlot.child?.instance) {
            null ->
                CallOverlay(callSlot.child?.instance) {
                    saved.SaveableStateProvider("stack") { Stack(component, childStack) }
                }
            else -> WipeContent(wipe)
        }
    }
}

@Composable
private fun Stack(component: RootComponent, childStack: ChildStack<*, Child>) {
    val transition = rememberCupertinoTransition()
    val pageBack = rememberPageBackHandler(component.backHandler, transition, onBack = component::onBackClicked)
    AnimatedChildStack(
        stack = pageBack.shown(childStack),
        modifier = Modifier.fillMaxSize(),
        animation =
            stackAnimation(
                predictiveBackParams = { transition.backParams(pageBack) },
                selector = { child, other, direction, _ ->
                    val (from, to) = if (direction.isExit) child to other else other to child
                    // Only a finished onboarding is a push. A launch goes from the blank page to its screen at once,
                    // and
                    // a wiped identity leaves the tabs at once: they must not stay visible while they slide away.
                    if (from.instance is Child.Onboarding && to.instance is Child.Tab) transition.animator else null
                },
            ),
    ) { child ->
        when (val instance = child.instance) {
            is Child.Waiting -> Waiting(instance)
            is Child.Onboarding -> OnboardingContent(instance.component)
            is Child.Tab -> MainTabContent(instance.component)
        }
    }
}

@Composable
internal fun Waiting(state: Child.Waiting) {
    Surface(Modifier.fillMaxSize()) {
        if (state.blocked) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    stringResource(if (state.failed) Res.string.waiting_failed else Res.string.waiting_blocked),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
            }
        }
    }
}
