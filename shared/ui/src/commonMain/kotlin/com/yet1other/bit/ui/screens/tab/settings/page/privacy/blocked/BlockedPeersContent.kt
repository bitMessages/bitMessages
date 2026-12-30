package com.yet1other.bit.ui.screens.tab.settings.page.privacy.blocked

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.PreviewBlockedPeersComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.home_snackbar_undo
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.settings_blocked
import com.yet1other.bit.resources.settings_blocked_body
import com.yet1other.bit.resources.settings_blocked_empty
import com.yet1other.bit.resources.settings_blocked_since
import com.yet1other.bit.resources.settings_unblock
import com.yet1other.bit.resources.settings_unblock_label
import com.yet1other.bit.resources.settings_unblocked
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.peerNameString
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsListPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPersonRow
import com.yet1other.bit.ui.screens.tab.settings.component.settingsDate
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Blocked people: each with the day and Unblock, or "Nobody is blocked." */
@Composable
internal fun BlockedPeersContent(component: BlockedPeersComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    NoticeEffect(component, snackbars)

    SettingsListPage(
        title = stringResource(Res.string.settings_blocked),
        onBack = component::onBackClicked,
        items = model.peers,
        key = { it.peer.value },
        note = stringResource(Res.string.settings_blocked_body),
        empty = stringResource(Res.string.settings_blocked_empty),
        emptyIcon = painterResource(Res.drawable.ic_block),
        modifier = modifier,
        snackbars = snackbars,
    ) { index, count, item ->
        SettingsPersonRow(
            index = index,
            count = count,
            avatar = { PeerAvatar(item.avatar, item.initial, AvatarSize.Medium) },
            action = stringResource(Res.string.settings_unblock),
            actionLabel = stringResource(Res.string.settings_unblock_label, peerNameText(item.name)),
            onAction = { component.onUnblockClicked(item.peer) },
            summary = stringResource(Res.string.settings_blocked_since, settingsDate(item.since)),
        ) {
            PeerNameLine(item.name, MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A new notice takes the place of one that is showing: its Undo is then gone. */
@Composable
private fun NoticeEffect(component: BlockedPeersComponent, host: SnackbarHostState) {
    LaunchedEffect(component, host) {
        component.notices.collectLatest { notice ->
            when (notice) {
                is Notice.Unblocked -> {
                    val answer =
                        host.showSnackbar(
                            message = getString(Res.string.settings_unblocked, peerNameString(notice.name)),
                            actionLabel = getString(Res.string.home_snackbar_undo),
                            duration = SnackbarDuration.Long,
                        )
                    if (answer == SnackbarResult.ActionPerformed) component.onUndoClicked(notice.peer)
                }
                Notice.NotSaved ->
                    host.showSnackbar(getString(Res.string.common_not_saved), duration = SnackbarDuration.Short)
            }
        }
    }
}

@Preview
@Composable
private fun BlockedPeersLightPreview() {
    AppTheme(darkTheme = false) { BlockedPeersContent(PreviewBlockedPeersComponent(count = 2)) }
}

@Preview
@Composable
private fun BlockedPeersDarkPreview() {
    AppTheme(darkTheme = true) { BlockedPeersContent(PreviewBlockedPeersComponent(count = 50)) }
}

@Preview
@Composable
private fun BlockedPeersEmptyPreview() {
    AppTheme(darkTheme = false) { BlockedPeersContent(PreviewBlockedPeersComponent(count = 0)) }
}
