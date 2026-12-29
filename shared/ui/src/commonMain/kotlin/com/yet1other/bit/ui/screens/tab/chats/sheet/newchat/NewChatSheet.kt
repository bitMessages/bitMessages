package com.yet1other.bit.ui.screens.tab.chats.sheet.newchat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Step
import com.yet1other.bit.ui.common.AppSheetSlot
import com.yet1other.bit.ui.common.SheetStepBack
import com.yet1other.bit.ui.common.SheetSteps
import com.yet1other.bit.ui.screens.avatar.AvatarPickerStep
import com.yet1other.bit.ui.screens.groups.name.GroupNameContent
import com.yet1other.bit.ui.screens.groups.people.GroupPeopleContent
import com.yet1other.bit.ui.screens.verify.scan.ScanCodeContent

/** New message, Scan QR code and the steps of New group in one sheet that keeps its height. Back goes one step; the scrim, a drag down and Close end all of it. */
@Composable
internal fun NewChatSheet(component: NewChatComponent?, onDismissRequest: () -> Unit) {
    AppSheetSlot(component, onDismissRequest) { NewChatSteps(it) }
}

@Composable
internal fun NewChatSteps(component: NewChatComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    SheetStepBack(enabled = stack.backStack.isNotEmpty(), onBack = component::onBackClicked)
    SheetSteps(component.stack, modifier.fillMaxSize()) { step ->
        when (step) {
            is Step.Message -> NewMessageContent(step.component)
            is Step.People -> GroupPeopleContent(step.component)
            is Step.Name -> GroupNameContent(step.component)
            is Step.Avatar -> AvatarPickerStep(step.component)
            is Step.Scan -> ScanCodeContent(step.component)
        }
    }
}
