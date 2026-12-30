package com.yet1other.bit.ui.screens.tab.settings.page.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.PreviewNotificationsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_notifications_off
import com.yet1other.bit.resources.ic_open_in_new
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_settings
import com.yet1other.bit.resources.live_title
import com.yet1other.bit.resources.notification_new_message
import com.yet1other.bit.resources.settings_muted
import com.yet1other.bit.resources.settings_notif_about
import com.yet1other.bit.resources.settings_notif_allow
import com.yet1other.bit.resources.settings_notif_live
import com.yet1other.bit.resources.settings_notif_lock
import com.yet1other.bit.resources.settings_notif_lock_header
import com.yet1other.bit.resources.settings_notif_lock_name
import com.yet1other.bit.resources.settings_notif_lock_now
import com.yet1other.bit.resources.settings_notif_lock_off
import com.yet1other.bit.resources.settings_notif_lock_on
import com.yet1other.bit.resources.settings_notif_lock_preview
import com.yet1other.bit.resources.settings_notif_lock_text
import com.yet1other.bit.resources.settings_notif_messages
import com.yet1other.bit.resources.settings_notif_messages_summary
import com.yet1other.bit.resources.settings_notif_note_android
import com.yet1other.bit.resources.settings_notif_note_ios
import com.yet1other.bit.resources.settings_notif_off_text
import com.yet1other.bit.resources.settings_notif_off_title
import com.yet1other.bit.resources.settings_notif_previews
import com.yet1other.bit.resources.settings_notif_previews_ios
import com.yet1other.bit.resources.settings_notif_system
import com.yet1other.bit.resources.settings_notif_system_android
import com.yet1other.bit.resources.settings_notif_system_android_summary
import com.yet1other.bit.resources.settings_notif_system_ios
import com.yet1other.bit.resources.settings_notif_system_ios_summary
import com.yet1other.bit.resources.settings_notif_without
import com.yet1other.bit.resources.settings_notifications
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.GroupedSwitchListItem
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.screens.tab.settings.component.CountRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsInfoRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsWarning
import com.yet1other.bit.ui.screens.tab.settings.component.WarningButton
import com.yet1other.bit.ui.screens.tab.settings.page.notifications.muted.MutedChatsContent
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 Notifications (Settings7 board). The model marks an iPhone with a null
 * [NotificationsComponent.Model.textOnLockScreen], and the words follow it. [showBack]: false when the page sits beside
 * the settings list.
 */
@Composable
internal fun NotificationsContent(
    component: NotificationsComponent,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { it.onBackClicked() },
        page = { MutedChatsContent(it) },
        modifier = modifier,
    ) {
        NotificationsPage(component, showBack)
    }
}

@Composable
private fun NotificationsPage(component: NotificationsComponent, showBack: Boolean) {
    val model by component.model.subscribeAsState()
    val textOnLockScreen = model.textOnLockScreen
    val iPhone = textOnLockScreen == null

    SettingsPage(
        title = stringResource(Res.string.settings_notifications),
        onBack = if (showBack) component::onBackClicked else null,
        notSaved = component.notSaved,
    ) {
        if (!model.allowed) {
            SettingsWarning(
                icon = painterResource(Res.drawable.ic_notifications_off),
                title = stringResource(Res.string.settings_notif_off_title),
                text = stringResource(Res.string.settings_notif_off_text),
            ) {
                WarningButton(stringResource(Res.string.settings_notif_allow), component::onAllowClicked)
            }
        }

        SettingsGroup(stringResource(Res.string.settings_notif_about)) {
            GroupedSwitchListItem(
                index = 0,
                count = 1,
                checked = model.messages,
                onCheckedChange = { component.onMessagesToggled() },
                modifier = Modifier.heightIn(min = SettingsRowMinHeight),
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_chat)) },
                supportingContent = { Text(stringResource(Res.string.settings_notif_messages_summary)) },
            ) {
                Text(stringResource(Res.string.settings_notif_messages))
            }
        }

        SettingsGroup(stringResource(Res.string.settings_notif_without)) {
            CountRow(
                index = 0,
                count = 2,
                icon = Res.drawable.ic_notifications_off,
                tone = SettingsTone.Neutral,
                title = stringResource(Res.string.settings_muted),
                number = model.muted,
                onClick = component::onMutedChatsClicked,
            )
            SettingsInfoRow(
                index = 1,
                count = 2,
                icon = painterResource(Res.drawable.ic_radar),
                tone = SettingsTone.Neutral,
                supportingContent = { Text(stringResource(Res.string.settings_notif_live)) },
            ) {
                Text(stringResource(Res.string.live_title))
            }
        }

        SettingsGroup(
            title = stringResource(Res.string.settings_notif_system),
            hint =
                stringResource(
                    if (iPhone) Res.string.settings_notif_note_ios else Res.string.settings_notif_note_android,
                ),
        ) {
            SettingsNavRow(
                index = 0,
                count = 1,
                title =
                    stringResource(
                        if (iPhone) Res.string.settings_notif_system_ios else Res.string.settings_notif_system_android,
                    ),
                onClick = component::onSystemSettingsClicked,
                modifier = Modifier.heightIn(min = SettingsRowMinHeight),
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_settings), SettingsTone.Neutral) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (iPhone) Res.string.settings_notif_system_ios_summary
                            else Res.string.settings_notif_system_android_summary,
                        ),
                    )
                },
                trailingContent = {
                    Icon(
                        painter = painterResource(Res.drawable.ic_open_in_new),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(AppTokens.Size.icon),
                    )
                },
            )
        }

        SettingsGroup(stringResource(Res.string.settings_notif_lock_header)) {
            if (textOnLockScreen != null) {
                GroupedSwitchListItem(
                    index = 0,
                    count = 1,
                    checked = textOnLockScreen,
                    onCheckedChange = { component.onTextOnLockScreenToggled() },
                    modifier = Modifier.heightIn(min = SettingsRowMinHeight),
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_lock)) },
                    supportingContent = {
                        Text(
                            stringResource(
                                if (textOnLockScreen) Res.string.settings_notif_lock_on
                                else Res.string.settings_notif_lock_off,
                            ),
                        )
                    },
                ) {
                    Text(stringResource(Res.string.settings_notif_lock))
                }
            } else {
                SettingsInfoRow(
                    index = 0,
                    count = 1,
                    icon = painterResource(Res.drawable.ic_lock),
                    supportingContent = { Text(stringResource(Res.string.settings_notif_previews_ios)) },
                ) {
                    Text(stringResource(Res.string.settings_notif_previews))
                }
            }
        }
        LockScreenPreview(showsText = textOnLockScreen == true)
    }
}

/** How a message looks on the lock screen with this choice. */
@Composable
private fun LockScreenPreview(showsText: Boolean) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(Res.string.settings_notif_lock_preview)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(colors.surfaceContainerHighest, RoundedCornerShape(GroupedListDefaults.OuterCorner))
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerAvatar(Avatar.Shape(index = 7, color = 4), initial = "", AvatarSize.Medium)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.settings_notif_lock_name), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    if (showsText) Res.string.settings_notif_lock_text else Res.string.notification_new_message,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            stringResource(Res.string.settings_notif_lock_now),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Top),
        )
    }
}

@Preview(heightDp = 900)
@Composable
private fun NotificationsLightPreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent()) }
}

@Preview(heightDp = 900)
@Composable
private fun NotificationsDarkPreview() {
    AppTheme(darkTheme = true) { NotificationsContent(PreviewNotificationsComponent(textOnLockScreen = true)) }
}

@Preview(heightDp = 900)
@Composable
private fun NotificationsNotAllowedPreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent(allowed = false)) }
}

@Preview(heightDp = 900)
@Composable
private fun NotificationsIPhonePreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent(textOnLockScreen = null)) }
}
