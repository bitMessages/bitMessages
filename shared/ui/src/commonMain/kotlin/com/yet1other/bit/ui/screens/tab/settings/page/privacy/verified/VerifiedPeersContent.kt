package com.yet1other.bit.ui.screens.tab.settings.page.privacy.verified

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.PreviewVerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.ic_verified_user
import com.yet1other.bit.resources.settings_open_profile_label
import com.yet1other.bit.resources.settings_verified_body
import com.yet1other.bit.resources.settings_verified_empty
import com.yet1other.bit.resources.settings_verified_header
import com.yet1other.bit.resources.settings_verified_since
import com.yet1other.bit.resources.settings_verify
import com.yet1other.bit.resources.settings_verify_summary
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.NotSavedEffect
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsListPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPersonRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.component.settingsDate
import com.yet1other.bit.ui.screens.tab.settings.page.qr.QrCodeContent
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Verified people: each with the day, opening the profile, and under them the way to the camera. */
@Composable
internal fun VerifiedPeersContent(component: VerifiedPeersComponent, modifier: Modifier = Modifier) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { it.onBackClicked() },
        page = { QrCodeContent(it) },
        modifier = modifier,
    ) {
        VerifiedPeersPage(component)
    }
}

@Composable
private fun VerifiedPeersPage(component: VerifiedPeersComponent) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    NotSavedEffect(component.notSaved, snackbars)
    SettingsListPage(
        title = stringResource(Res.string.settings_verified_header),
        onBack = component::onBackClicked,
        items = model.peers,
        key = { it.peer.value },
        note = stringResource(Res.string.settings_verified_body),
        empty = stringResource(Res.string.settings_verified_empty),
        emptyIcon = painterResource(Res.drawable.ic_verified_user),
        snackbars = snackbars,
        footer = {
            SettingsNavRow(
                index = 0,
                count = 1,
                title = stringResource(Res.string.settings_verify),
                onClick = component::onVerifySomebodyClicked,
                modifier = Modifier.heightIn(min = SettingsRowMinHeight),
                leadingContent = {
                    SettingsRowIcon(painterResource(Res.drawable.ic_qr_code_scanner), SettingsTone.Primary)
                },
                supportingContent = { Text(stringResource(Res.string.settings_verify_summary)) },
                trailingContent = { SettingsChevron() },
            )
        },
    ) { index, count, item ->
        SettingsPersonRow(
            index = index,
            count = count,
            avatar = { PeerAvatar(item.avatar, item.initial, AvatarSize.Medium) },
            onClick = { component.onPeerClicked(item.peer) },
            onClickLabel = stringResource(Res.string.settings_open_profile_label, peerNameText(item.name)),
            summary = stringResource(Res.string.settings_verified_since, settingsDate(item.since)),
        ) {
            PeerNameLine(item.name, MaterialTheme.typography.bodyLarge)
        }
    }
}

@Preview
@Composable
private fun VerifiedPeersLightPreview() {
    AppTheme(darkTheme = false) { VerifiedPeersContent(PreviewVerifiedPeersComponent(count = 2)) }
}

@Preview
@Composable
private fun VerifiedPeersEmptyPreview() {
    AppTheme(darkTheme = true) { VerifiedPeersContent(PreviewVerifiedPeersComponent(count = 0)) }
}
