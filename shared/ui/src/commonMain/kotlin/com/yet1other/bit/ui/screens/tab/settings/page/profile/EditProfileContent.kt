package com.yet1other.bit.ui.screens.tab.settings.page.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.FullPage
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.NotSaved
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Sheet
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_save
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.ic_key
import com.yet1other.bit.resources.ic_qr_code
import com.yet1other.bit.resources.ic_tag
import com.yet1other.bit.resources.profile_edit_avatar
import com.yet1other.bit.resources.profile_edit_avatar_old
import com.yet1other.bit.resources.profile_edit_code
import com.yet1other.bit.resources.profile_edit_discard
import com.yet1other.bit.resources.profile_edit_discard_body
import com.yet1other.bit.resources.profile_edit_discard_title
import com.yet1other.bit.resources.profile_edit_fingerprint
import com.yet1other.bit.resources.profile_edit_identity
import com.yet1other.bit.resources.profile_edit_keep
import com.yet1other.bit.resources.profile_edit_name
import com.yet1other.bit.resources.profile_edit_name_help
import com.yet1other.bit.resources.profile_edit_name_longest
import com.yet1other.bit.resources.profile_edit_name_old
import com.yet1other.bit.resources.profile_edit_qr
import com.yet1other.bit.resources.profile_edit_title
import com.yet1other.bit.resources.settings_my_qr
import com.yet1other.bit.resources.settings_nickname_left
import com.yet1other.bit.resources.settings_no_recovery
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.nicknameErrorText
import com.yet1other.bit.ui.screens.avatar.AvatarButton
import com.yet1other.bit.ui.screens.avatar.AvatarPickerSheet
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsInfoRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsWarning
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import com.yet1other.bit.ui.screens.tab.settings.page.qr.QrCodeContent
import com.yet1other.bit.ui.screens.verify.mono
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Edit profile (Profile-new board): the avatar and the name, saved together, and what the key of this phone shows of
 * you.
 */
@Composable
internal fun EditProfileContent(component: EditProfileComponent, modifier: Modifier = Modifier) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { page ->
            when (page) {
                is FullPage.QrCode -> page.component.onBackClicked()
            }
        },
        page = { page ->
            when (page) {
                is FullPage.QrCode -> QrCodeContent(page.component)
            }
        },
        modifier = modifier,
    ) {
        Form(component)
    }

    val dialogSlot by component.dialogSlot.subscribeAsState()
    when (dialogSlot.child?.instance) {
        Dialog.DiscardChanges ->
            ConfirmDialog(
                title = stringResource(Res.string.profile_edit_discard_title),
                text = stringResource(Res.string.profile_edit_discard_body),
                confirmLabel = stringResource(Res.string.profile_edit_discard),
                onConfirm = component::onDiscardClicked,
                dismissLabel = stringResource(Res.string.profile_edit_keep),
                onDismissRequest = component::onDialogDismissed,
                destructive = true,
            )
        null -> Unit
    }

    val sheetSlot by component.sheetSlot.subscribeAsState()
    when (val sheet = sheetSlot.child?.instance) {
        is Sheet.AvatarPicker -> AvatarPickerSheet(sheet.component)
        null -> Unit
    }
}

@Composable
private fun Form(component: EditProfileComponent) {
    val model by component.model.subscribeAsState()
    val focus = LocalFocusManager.current
    SettingsPage(
        title = stringResource(Res.string.profile_edit_title),
        onBack = component::onBackClicked,
        closes = true,
        action = {
            Button(component::onSaveClicked, settingsButtonShapes(), enabled = model.canSave) {
                Text(stringResource(Res.string.action_save))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AvatarButton(
                avatar = model.avatar,
                initial = model.initial,
                ringColor = GroupedListDefaults.pageColor,
                onClick = component::onAvatarClicked,
                size = AvatarSize.Hero,
                badgeSize = 36.dp,
                badgeColor = MaterialTheme.colorScheme.primary,
            )
            // The avatar says the same to a screen reader.
            TextButton(component::onAvatarClicked, settingsButtonShapes(), Modifier.clearAndSetSemantics {}) {
                Text(stringResource(Res.string.profile_edit_avatar))
            }
        }
        model.notSaved?.let { what ->
            SettingsWarning(
                icon = painterResource(Res.drawable.ic_error),
                title = stringResource(Res.string.common_not_saved),
                text =
                    stringResource(
                        when (what) {
                            NotSaved.Name -> Res.string.profile_edit_name_old
                            NotSaved.Avatar -> Res.string.profile_edit_avatar_old
                        },
                    ),
            )
        }
        OutlinedTextField(
            value = model.name,
            onValueChange = component::onNameChanged,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            label = { Text(stringResource(Res.string.profile_edit_name)) },
            supportingText = { NameHelp(model) },
            isError = model.error != null,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Identity(model, component::onMyQrCodeClicked)
    }
}

/** Why the name cannot be saved, that no more fits, or who sees it; and how much still fits. */
@Composable
private fun NameHelp(model: EditProfileComponent.Model) {
    val error = model.error
    val left = model.left
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text =
                when {
                    error != null -> nicknameErrorText(error)
                    left == 0 -> stringResource(Res.string.profile_edit_name_longest)
                    else -> stringResource(Res.string.profile_edit_name_help)
                },
            modifier = Modifier.weight(1f),
        )
        if (left != null) Text(pluralStringResource(Res.plurals.settings_nickname_left, left, left))
    }
}

@Composable
private fun Identity(model: EditProfileComponent.Model, onMyQrCodeClicked: () -> Unit) {
    val spelled = spelledCode(model.code)
    SettingsGroup(stringResource(Res.string.profile_edit_identity), stringResource(Res.string.settings_no_recovery)) {
        SettingsInfoRow(
            index = 0,
            count = 3,
            icon = painterResource(Res.drawable.ic_tag),
            supportingContent = { Text(stringResource(Res.string.profile_edit_code, model.name.trim())) },
        ) {
            Text(
                "#${model.code}",
                style = MaterialTheme.typography.bodyLarge.mono(),
                modifier = Modifier.semantics { contentDescription = spelled },
            )
        }
        SettingsInfoRow(
            index = 1,
            count = 3,
            icon = painterResource(Res.drawable.ic_key),
            supportingContent = { Fingerprint(model.fingerprint) },
        ) {
            Text(stringResource(Res.string.profile_edit_fingerprint))
        }
        SettingsNavRow(
            index = 2,
            count = 3,
            title = stringResource(Res.string.settings_my_qr),
            onClick = onMyQrCodeClicked,
            leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_qr_code), SettingsTone.Primary) },
            supportingContent = { Text(stringResource(Res.string.profile_edit_qr)) },
            trailingContent = { SettingsChevron() },
        )
    }
}

/** The 8 groups; a group is never broken. A screen reader spells them. */
@Composable
private fun Fingerprint(fingerprint: String) {
    val groups = fingerprint.split(' ')
    val spelled = groups.joinToString(", ") { it.toList().joinToString(" ") }
    FlowRow(
        Modifier.clearAndSetSemantics { contentDescription = spelled },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        groups.forEach { Text(it, style = MaterialTheme.typography.bodyMedium.mono(), softWrap = false) }
    }
}

private fun spelledCode(code: String): String = code.toList().joinToString(" ")

@Preview
@Composable
private fun EditProfileLightPreview() {
    AppTheme(darkTheme = false) { EditProfileContent(PreviewEditProfileComponent()) }
}

@Preview
@Composable
private fun EditProfileNotSavedDarkPreview() {
    AppTheme(darkTheme = true) {
        EditProfileContent(PreviewEditProfileComponent("Alex K", canSave = true, notSaved = NotSaved.Name))
    }
}

@Preview
@Composable
private fun EditProfileLongestPreview() {
    AppTheme(darkTheme = false) {
        EditProfileContent(PreviewEditProfileComponent("Alex K from the north gate camp1", left = 0, canSave = true))
    }
}

@Preview
@Composable
private fun EditProfileErrorPreview() {
    AppTheme(darkTheme = false) {
        EditProfileContent(PreviewEditProfileComponent("C#", error = NicknameCheck.HasNumberSign))
    }
}

@Preview
@Composable
private fun EditProfileDiscardPreview() {
    AppTheme(darkTheme = false) {
        EditProfileContent(PreviewEditProfileComponent("Alex K", canSave = true, dialog = Dialog.DiscardChanges))
    }
}

@Preview(fontScale = 2f)
@Composable
private fun EditProfileLargeTextPreview() {
    AppTheme(darkTheme = true) { EditProfileContent(PreviewEditProfileComponent()) }
}
