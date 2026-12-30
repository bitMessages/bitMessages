package com.yet1other.bit.ui.screens.tab.settings.page.privacy

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.privacy.PreviewPrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent.FullPage
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.ic_bookmark
import com.yet1other.bit.resources.ic_done_all
import com.yet1other.bit.resources.ic_keyboard
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_verified_user
import com.yet1other.bit.resources.live_title
import com.yet1other.bit.resources.saved_wipe_erase
import com.yet1other.bit.resources.saved_wipe_erase_off
import com.yet1other.bit.resources.saved_wipe_erase_on
import com.yet1other.bit.resources.saved_wipe_header
import com.yet1other.bit.resources.saved_wipe_note
import com.yet1other.bit.resources.settings_blocked
import com.yet1other.bit.resources.settings_encryption
import com.yet1other.bit.resources.settings_encryption_chats
import com.yet1other.bit.resources.settings_encryption_chats_summary
import com.yet1other.bit.resources.settings_encryption_live
import com.yet1other.bit.resources.settings_name_avatar
import com.yet1other.bit.resources.settings_name_avatar_summary
import com.yet1other.bit.resources.settings_others_see
import com.yet1other.bit.resources.settings_people
import com.yet1other.bit.resources.settings_privacy
import com.yet1other.bit.resources.settings_read_receipts
import com.yet1other.bit.resources.settings_read_receipts_summary
import com.yet1other.bit.resources.settings_typing_indicator
import com.yet1other.bit.resources.settings_typing_indicator_summary
import com.yet1other.bit.resources.settings_verified_header
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.GroupedSwitchListItem
import com.yet1other.bit.ui.screens.tab.settings.component.CountRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsInfoRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.blocked.BlockedPeersContent
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.verified.VerifiedPeersContent
import com.yet1other.bit.ui.screens.tab.settings.page.profile.EditProfileContent
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** C10 Privacy and security (Settings7 board). [showBack]: false when the page sits beside the settings list. */
@Composable
internal fun PrivacyContent(component: PrivacyComponent, modifier: Modifier = Modifier, showBack: Boolean = true) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { page ->
            when (page) {
                is FullPage.Blocked -> page.component.onBackClicked()
                is FullPage.Verified -> page.component.onBackClicked()
                is FullPage.EditProfile -> page.component.onBackClicked()
            }
        },
        page = { page ->
            when (page) {
                is FullPage.Blocked -> BlockedPeersContent(page.component)
                is FullPage.Verified -> VerifiedPeersContent(page.component)
                is FullPage.EditProfile -> EditProfileContent(page.component)
            }
        },
        modifier = modifier,
    ) {
        PrivacyPage(component, showBack)
    }
}

@Composable
private fun PrivacyPage(component: PrivacyComponent, showBack: Boolean) {
    val model by component.model.subscribeAsState()
    val rowModifier = Modifier.heightIn(min = SettingsRowMinHeight)

    SettingsPage(
        title = stringResource(Res.string.settings_privacy),
        onBack = if (showBack) component::onBackClicked else null,
        notSaved = component.notSaved,
    ) {
        SettingsGroup(stringResource(Res.string.settings_people)) {
            CountRow(
                index = 0,
                count = 2,
                icon = Res.drawable.ic_verified_user,
                tone = SettingsTone.Primary,
                title = stringResource(Res.string.settings_verified_header),
                number = model.verified,
                onClick = component::onVerifiedClicked,
            )
            CountRow(
                index = 1,
                count = 2,
                icon = Res.drawable.ic_block,
                tone = SettingsTone.Primary,
                title = stringResource(Res.string.settings_blocked),
                number = model.blocked,
                onClick = component::onBlockedClicked,
            )
        }

        SettingsGroup(stringResource(Res.string.settings_others_see)) {
            GroupedSwitchListItem(
                index = 0,
                count = 3,
                checked = model.readReceipts,
                onCheckedChange = { component.onReadReceiptsToggled() },
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_done_all)) },
                supportingContent = { Text(stringResource(Res.string.settings_read_receipts_summary)) },
            ) {
                Text(stringResource(Res.string.settings_read_receipts))
            }
            GroupedSwitchListItem(
                index = 1,
                count = 3,
                checked = model.typingIndicator,
                onCheckedChange = { component.onTypingIndicatorToggled() },
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_keyboard)) },
                supportingContent = { Text(stringResource(Res.string.settings_typing_indicator_summary)) },
            ) {
                Text(stringResource(Res.string.settings_typing_indicator))
            }
            SettingsNavRow(
                index = 2,
                count = 3,
                title = stringResource(Res.string.settings_name_avatar),
                onClick = component::onEditProfileClicked,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_person)) },
                supportingContent = { Text(stringResource(Res.string.settings_name_avatar_summary)) },
                trailingContent = { SettingsChevron() },
            )
        }

        SettingsGroup(stringResource(Res.string.settings_encryption)) {
            SettingsInfoRow(
                index = 0,
                count = 2,
                icon = painterResource(Res.drawable.ic_lock),
                tone = SettingsTone.Tertiary,
                supportingContent = { Text(stringResource(Res.string.settings_encryption_chats_summary)) },
            ) {
                Text(stringResource(Res.string.settings_encryption_chats))
            }
            SettingsInfoRow(
                index = 1,
                count = 2,
                icon = painterResource(Res.drawable.ic_radar),
                tone = SettingsTone.Tertiary,
                supportingContent = { Text(stringResource(Res.string.settings_encryption_live)) },
            ) {
                Text(stringResource(Res.string.live_title))
            }
        }

        SettingsGroup(stringResource(Res.string.saved_wipe_header), hint = stringResource(Res.string.saved_wipe_note)) {
            GroupedSwitchListItem(
                index = 0,
                count = 1,
                checked = model.eraseSaved,
                onCheckedChange = { component.onEraseSavedToggled() },
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_bookmark), SettingsTone.Error) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (model.eraseSaved) Res.string.saved_wipe_erase_on else Res.string.saved_wipe_erase_off,
                        ),
                    )
                },
            ) {
                Text(stringResource(Res.string.saved_wipe_erase))
            }
        }
    }
}

@Preview(heightDp = 900)
@Composable
private fun PrivacyLightPreview() {
    AppTheme(darkTheme = false) { PrivacyContent(PreviewPrivacyComponent()) }
}

@Preview(heightDp = 900)
@Composable
private fun PrivacyDarkPreview() {
    AppTheme(darkTheme = true) { PrivacyContent(PreviewPrivacyComponent()) }
}
