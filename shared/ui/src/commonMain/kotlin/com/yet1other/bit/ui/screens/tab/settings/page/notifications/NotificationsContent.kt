package com.yet1other.bit.ui.screens.tab.settings.page.notifications

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.PreviewNotificationsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_add_reaction
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_notifications
import com.yet1other.bit.resources.ic_notifications_off
import com.yet1other.bit.resources.ic_open_in_new
import com.yet1other.bit.resources.ic_schedule
import com.yet1other.bit.resources.ic_tune
import com.yet1other.bit.resources.settings_notif_allow
import com.yet1other.bit.resources.settings_notif_allow_summary
import com.yet1other.bit.resources.settings_notif_groups
import com.yet1other.bit.resources.settings_notif_groups_summary
import com.yet1other.bit.resources.settings_notif_lock
import com.yet1other.bit.resources.settings_notif_lock_off
import com.yet1other.bit.resources.settings_notif_lock_on
import com.yet1other.bit.resources.settings_notif_messages
import com.yet1other.bit.resources.settings_notif_messages_summary
import com.yet1other.bit.resources.settings_notif_note_android
import com.yet1other.bit.resources.settings_notif_note_ios
import com.yet1other.bit.resources.settings_notif_note_muted
import com.yet1other.bit.resources.settings_notif_previews
import com.yet1other.bit.resources.settings_notif_previews_ios
import com.yet1other.bit.resources.settings_notif_privacy_header
import com.yet1other.bit.resources.settings_notif_reactions
import com.yet1other.bit.resources.settings_notif_reactions_summary
import com.yet1other.bit.resources.settings_notif_system_android
import com.yet1other.bit.resources.settings_notif_system_android_summary
import com.yet1other.bit.resources.settings_notif_system_ios
import com.yet1other.bit.resources.settings_notif_system_ios_summary
import com.yet1other.bit.resources.settings_notifications
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.common.GroupedSwitchListItem
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNote
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 Notifications: a row that offers to allow them while the system does not; Messages, Groups and Reactions (a
 * null one has no row); Privacy: Text on lock screen (Android switch) or "Previews on
 * lock screen, set by iPhone"; the system notification settings; the notes on muted chats and background delivery.
 * The Model marks iPhone with a null [NotificationsComponent.Model.textOnLockScreen], so the page's iPhone wording
 * follows it. [showBack]: false when the page sits beside the settings list.
 */
@Composable
internal fun NotificationsContent(
    component: NotificationsComponent,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
) {
    val model by component.model.subscribeAsState()
    val rowModifier = Modifier.heightIn(min = SettingsRowMinHeight)
    val textOnLockScreen = model.textOnLockScreen
    val iPhone = textOnLockScreen == null

    SettingsPage(
        title = stringResource(Res.string.settings_notifications),
        onBack = if (showBack) component::onBackClicked else null,
        modifier = modifier,
        notSaved = component.notSaved,
    ) {
        if (!model.allowed) {
            GroupedListSection {
                GroupedListItem(
                    index = 0,
                    count = 1,
                    onClick = component::onAllowClicked,
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_notifications)) },
                    supportingContent = { Text(stringResource(Res.string.settings_notif_allow_summary)) },
                ) { Text(stringResource(Res.string.settings_notif_allow)) }
            }
        }

        val groups = model.groups
        val reactions = model.reactions
        val kindCount = 1 + listOfNotNull(groups, reactions).size
        GroupedListSection {
            GroupedSwitchListItem(
                index = 0,
                count = kindCount,
                checked = model.messages,
                onCheckedChange = { component.onMessagesToggled() },
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_chat)) },
                supportingContent = { Text(stringResource(Res.string.settings_notif_messages_summary)) },
            ) { Text(stringResource(Res.string.settings_notif_messages)) }
            if (groups != null) {
                GroupedSwitchListItem(
                    index = 1,
                    count = kindCount,
                    checked = groups,
                    onCheckedChange = { component.onGroupsToggled() },
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_group)) },
                    supportingContent = { Text(stringResource(Res.string.settings_notif_groups_summary)) },
                ) { Text(stringResource(Res.string.settings_notif_groups)) }
            }
            if (reactions != null) {
                GroupedSwitchListItem(
                    index = kindCount - 1,
                    count = kindCount,
                    checked = reactions,
                    onCheckedChange = { component.onReactionsToggled() },
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_add_reaction)) },
                    supportingContent = { Text(stringResource(Res.string.settings_notif_reactions_summary)) },
                ) { Text(stringResource(Res.string.settings_notif_reactions)) }
            }
        }

        val privacyCount = if (model.canOpenSystemSettings) 2 else 1
        GroupedListSection(header = stringResource(Res.string.settings_notif_privacy_header)) {
            if (textOnLockScreen != null) {
                GroupedSwitchListItem(
                    index = 0,
                    count = privacyCount,
                    checked = textOnLockScreen,
                    onCheckedChange = { component.onTextOnLockScreenToggled() },
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_lock)) },
                    supportingContent = {
                        Text(
                            stringResource(
                                if (textOnLockScreen) Res.string.settings_notif_lock_on else Res.string.settings_notif_lock_off,
                            ),
                        )
                    },
                ) { Text(stringResource(Res.string.settings_notif_lock)) }
            } else {
                // The system decides on iPhone: a static row that says so.
                GroupedListItem(
                    index = 0,
                    count = privacyCount,
                    onClick = null,
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_lock)) },
                    supportingContent = { Text(stringResource(Res.string.settings_notif_previews_ios)) },
                ) { Text(stringResource(Res.string.settings_notif_previews)) }
            }
            if (model.canOpenSystemSettings) {
                GroupedListItem(
                    index = 1,
                    count = privacyCount,
                    onClick = component::onSystemSettingsClicked,
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_tune)) },
                    supportingContent = {
                        Text(
                            stringResource(
                                if (iPhone) {
                                    Res.string.settings_notif_system_ios_summary
                                } else {
                                    Res.string.settings_notif_system_android_summary
                                },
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
                ) {
                    Text(
                        stringResource(
                            if (iPhone) Res.string.settings_notif_system_ios else Res.string.settings_notif_system_android,
                        ),
                    )
                }
            }
        }

        // Notes: padding 0 16 16, 8 dp apart.
        SettingsNote(
            icon = painterResource(Res.drawable.ic_notifications_off),
            text = stringResource(Res.string.settings_notif_note_muted),
            padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        SettingsNote(
            icon = painterResource(if (iPhone) Res.drawable.ic_schedule else Res.drawable.ic_bluetooth),
            text = stringResource(if (iPhone) Res.string.settings_notif_note_ios else Res.string.settings_notif_note_android),
            padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        )
    }
}

@Preview
@Composable
private fun NotificationsLightPreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent()) }
}

@Preview
@Composable
private fun NotificationsDarkPreview() {
    AppTheme(darkTheme = true) { NotificationsContent(PreviewNotificationsComponent(textOnLockScreen = true)) }
}

@Preview
@Composable
private fun NotificationsNotAllowedPreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent(allowed = false)) }
}

@Preview
@Composable
private fun NotificationsIPhonePreview() {
    AppTheme(darkTheme = false) { NotificationsContent(PreviewNotificationsComponent(textOnLockScreen = null)) }
}
