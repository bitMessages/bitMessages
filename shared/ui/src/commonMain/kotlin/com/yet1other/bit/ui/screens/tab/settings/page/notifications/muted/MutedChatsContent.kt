package com.yet1other.bit.ui.screens.tab.settings.page.notifications.muted

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Title
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.PreviewMutedChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.ic_notifications
import com.yet1other.bit.resources.settings_muted
import com.yet1other.bit.resources.settings_muted_empty
import com.yet1other.bit.resources.settings_muted_note
import com.yet1other.bit.resources.settings_unmute
import com.yet1other.bit.resources.settings_unmute_label
import com.yet1other.bit.resources.settings_unmuted
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.peerNameString
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsListPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPersonRow
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Muted chats: each with Unmute, or how to mute one. */
@Composable
internal fun MutedChatsContent(component: MutedChatsComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collectLatest { notice ->
            val text = when (notice) {
                is Notice.Unmuted -> getString(Res.string.settings_unmuted, notice.title.string())
                Notice.NotSaved -> getString(Res.string.common_not_saved)
            }
            snackbars.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }

    SettingsListPage(
        title = stringResource(Res.string.settings_muted),
        onBack = component::onBackClicked,
        items = model.chats,
        key = { it.chat.value },
        note = stringResource(Res.string.settings_muted_note),
        empty = stringResource(Res.string.settings_muted_empty),
        emptyIcon = painterResource(Res.drawable.ic_notifications),
        modifier = modifier,
        snackbars = snackbars,
    ) { index, count, item ->
        val name = when (val title = item.title) {
            is Title.Person -> peerNameText(title.name)
            is Title.Group -> "\u2068${title.name}\u2069"
        }
        SettingsPersonRow(
            index = index,
            count = count,
            avatar = {
                when (val title = item.title) {
                    is Title.Person -> PeerAvatar(item.avatar, title.name.initial, colorIndex = null, AvatarSize.Medium)
                    is Title.Group -> GroupAvatar(title.name, item.avatar, AvatarSize.Medium)
                }
            },
            action = stringResource(Res.string.settings_unmute),
            actionLabel = stringResource(Res.string.settings_unmute_label, name),
            onAction = { component.onUnmuteClicked(item.chat) },
        ) {
            when (val title = item.title) {
                is Title.Person -> PeerNameLine(title.name, MaterialTheme.typography.bodyLarge)
                is Title.Group -> Text(title.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private suspend fun Title.string(): String = when (this) {
    is Title.Person -> peerNameString(name)
    is Title.Group -> "\u2068$name\u2069"
}

@Preview
@Composable
private fun MutedChatsLightPreview() {
    AppTheme(darkTheme = false) { MutedChatsContent(PreviewMutedChatsComponent()) }
}

@Preview
@Composable
private fun MutedChatsEmptyPreview() {
    AppTheme(darkTheme = true) { MutedChatsContent(PreviewMutedChatsComponent(empty = true)) }
}
