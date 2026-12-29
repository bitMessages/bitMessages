package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chats_no_selection
import com.yet1other.bit.ui.common.AppChildPanels
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.LocalTwoPanes
import com.yet1other.bit.ui.screens.chat.ChatContent
import com.yet1other.bit.ui.screens.groups.InviteContent
import com.yet1other.bit.ui.screens.groups.LeaveGroupDialog
import com.yet1other.bit.ui.screens.groups.info.GroupInfoContent
import com.yet1other.bit.ui.screens.profile.ProfileContent
import com.yet1other.bit.ui.screens.tab.main.PanelPlaceholder
import org.jetbrains.compose.resources.stringResource

/**
 * The Chats tab: the list (Home), the open chat, and the peer's profile or the group's page. On one pane each covers the one before; on
 * two panes the list and the chat are side by side at 40/60 (the profile then sits beside the chat). Back closes
 * the profile first, then the chat, with the predictive back animation. "New group" is a page over all of it.
 */
@Composable
fun ChatsPanelContent(
    component: ChatsPanelComponent,
    modifier: Modifier = Modifier,
) {
    val panels by component.panels.subscribeAsState()
    val twoPanes = panels.mode != ChildPanelsMode.SINGLE

    // The page stands outside the panels, which tell only their own pages that there are two panes.
    CompositionLocalProvider(LocalTwoPanes provides twoPanes) {
        AppPageSlot(
            slot = component.pageSlot,
            backHandler = component.backHandler,
            onBack = { it.onCloseClicked() },
            page = { InviteContent(it) },
            modifier = modifier,
            backPriority = ChatsPanelComponent.PAGE_BACK_PRIORITY,
        ) {
            AppChildPanels(
                panels = component.panels,
                backHandler = component.backHandler,
                onBack = component::onBackClicked,
                mainChild = {
                    ChatsContent(
                        component = it.instance,
                        selected = if (twoPanes) panels.details?.instance?.id else null,
                        search = component.search,
                    )
                },
                detailsChild = { ChatContent(component = it.instance.component, showBack = !twoPanes) },
                extraChild = {
                    when (val extra = it.instance) {
                        is ChatsPanelComponent.Extra.Profile -> ProfileContent(extra.component)
                        is ChatsPanelComponent.Extra.Group -> GroupInfoContent(extra.component)
                    }
                },
                secondPanelPlaceholder = { PanelPlaceholder(stringResource(Res.string.chats_no_selection)) },
            )
        }
    }

    component.dialogSlot.subscribeAsState().value.child?.instance?.let { LeaveGroupDialog(it) }
}
