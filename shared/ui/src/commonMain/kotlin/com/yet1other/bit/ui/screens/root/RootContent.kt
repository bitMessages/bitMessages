package com.yet1other.bit.ui.screens.root

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.materialPredictiveBackAnimatable
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.predictiveBackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.waiting_blocked
import com.yet1other.bit.ui.screens.onboarding.OnboardingContent
import com.yet1other.bit.ui.screens.tab.main.MainTabContent
import com.yet1other.bit.ui.screens.wipe.WipeContent
import org.jetbrains.compose.resources.stringResource

@Composable
fun RootContent(component: RootComponent, modifier: Modifier = Modifier) {
    val childStack by component.stack.subscribeAsState()
    val wipeSlot by component.wipeSlot.subscribeAsState()

    Box(modifier.fillMaxSize()) {
        Stack(component, childStack)
        // C11 covers whatever the stack shows; its back callback runs before the stack's.
        wipeSlot.child?.instance?.let { WipeContent(it) }
    }
}

@Composable
private fun Stack(component: RootComponent, childStack: ChildStack<*, RootComponent.Child>) {
    Children(
        stack = childStack,
        modifier = Modifier.fillMaxSize(),
        animation = predictiveBackAnimation(
            backHandler = component.backHandler,
            selector = { backEvent, _, _ ->
                materialPredictiveBackAnimatable(
                    initialBackEvent = backEvent,
                )
            },
            onBack = component::onBackClicked,
        ),
    ) { child ->
        when (val instance = child.instance) {
            is RootComponent.Child.Waiting -> Waiting(instance.blocked)
            is RootComponent.Child.Onboarding -> OnboardingContent(instance.component)
            is RootComponent.Child.Tab -> MainTabContent(instance.component)
        }
    }
}

@Composable
private fun Waiting(blocked: Boolean) {
    Surface(Modifier.fillMaxSize()) {
        if (blocked) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    stringResource(Res.string.waiting_blocked),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
            }
        }
    }
}
