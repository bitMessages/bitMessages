package com.yet1other.bit.ui.screens.tab.settings.page.data

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.PreviewDataStorageComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.data_download
import com.yet1other.bit.resources.data_download_note
import com.yet1other.bit.resources.data_files
import com.yet1other.bit.resources.data_files_after_tap
import com.yet1other.bit.resources.data_files_after_tap_body
import com.yet1other.bit.resources.data_files_body
import com.yet1other.bit.resources.data_files_known
import com.yet1other.bit.resources.data_files_known_body
import com.yet1other.bit.resources.data_files_known_option
import com.yet1other.bit.resources.data_files_title
import com.yet1other.bit.resources.data_files_verified
import com.yet1other.bit.resources.data_files_verified_body
import com.yet1other.bit.resources.data_files_verified_option
import com.yet1other.bit.resources.data_free
import com.yet1other.bit.resources.data_keep
import com.yet1other.bit.resources.data_keep_body
import com.yet1other.bit.resources.data_keep_forever
import com.yet1other.bit.resources.data_keep_media
import com.yet1other.bit.resources.data_keep_month
import com.yet1other.bit.resources.data_keep_three_days
import com.yet1other.bit.resources.data_keep_title
import com.yet1other.bit.resources.data_keep_week
import com.yet1other.bit.resources.data_live_day
import com.yet1other.bit.resources.data_low
import com.yet1other.bit.resources.data_media
import com.yet1other.bit.resources.data_media_summary
import com.yet1other.bit.resources.data_mesh
import com.yet1other.bit.resources.data_passed_on
import com.yet1other.bit.resources.data_passed_on_note
import com.yet1other.bit.resources.data_passed_on_summary
import com.yet1other.bit.resources.data_storage
import com.yet1other.bit.resources.data_title
import com.yet1other.bit.resources.data_used
import com.yet1other.bit.resources.ic_description
import com.yet1other.bit.resources.ic_photo_library
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_route
import com.yet1other.bit.resources.ic_schedule
import com.yet1other.bit.resources.settings_live_clear
import com.yet1other.bit.resources.settings_live_history
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.TextBesideButton
import com.yet1other.bit.ui.screens.chat.component.bytesText
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsInfoRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.dialog.choice.ChoiceDialog
import com.yet1other.bit.ui.screens.tab.settings.page.data.storage.StorageBar
import com.yet1other.bit.ui.screens.tab.settings.page.data.storage.StorageContent
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** C10 Data and storage (Data-new board, ADR-063). [showBack]: false when the page sits beside the settings list. */
@Composable
internal fun DataStorageContent(
    component: DataStorageComponent,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { it.onBackClicked() },
        page = { StorageContent(it) },
        modifier = modifier,
    ) {
        DataStoragePage(component, showBack)
    }
}

@Composable
private fun DataStoragePage(component: DataStorageComponent, showBack: Boolean) {
    val model by component.model.subscribeAsState()
    val rowModifier = Modifier.heightIn(min = SettingsRowMinHeight)

    SettingsPage(
        title = stringResource(Res.string.data_title),
        onBack = if (showBack) component::onBackClicked else null,
        notSaved = component.notSaved,
    ) {
        SettingsGroup { UsageCard(model.usage, model.low, component::onStorageClicked) }

        SettingsGroup(stringResource(Res.string.data_download), hint = stringResource(Res.string.data_download_note)) {
            SettingsInfoRow(
                index = 0,
                count = 2,
                icon = painterResource(Res.drawable.ic_photo_library),
                supportingContent = { Text(stringResource(Res.string.data_media_summary)) },
            ) {
                Text(stringResource(Res.string.data_media))
            }
            SettingsNavRow(
                index = 1,
                count = 2,
                title = stringResource(Res.string.data_files),
                onClick = component::onFileDownloadsClicked,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_description)) },
                value =
                    stringResource(
                        when (model.fileDownloads) {
                            FileDownloads.AfterTap -> Res.string.data_files_after_tap
                            FileDownloads.Verified -> Res.string.data_files_verified
                            FileDownloads.Known -> Res.string.data_files_known
                        },
                    ),
            )
        }

        SettingsGroup(stringResource(Res.string.data_keep)) {
            SettingsNavRow(
                index = 0,
                count = 2,
                title = stringResource(Res.string.data_keep_media),
                onClick = component::onKeepingClicked,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_schedule), SettingsTone.Primary) },
                value = keepingLabel(model.keeping),
            )
            SettingsNavRow(
                index = 1,
                count = 2,
                title = stringResource(Res.string.settings_live_history),
                onClick = component::onLiveHistoryClicked,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_public), SettingsTone.Primary) },
                value = liveHistoryLabel(model.liveHistory),
            )
        }

        SettingsGroup(stringResource(Res.string.data_mesh), hint = stringResource(Res.string.data_passed_on_note)) {
            SettingsInfoRow(
                index = 0,
                count = 1,
                icon = painterResource(Res.drawable.ic_route),
                tone = SettingsTone.Tertiary,
                supportingContent = { Text(stringResource(Res.string.data_passed_on_summary)) },
            ) {
                TextBesideButton(minTextWidth = Dp.Infinity, gapUnder = 0.dp) {
                    Text(stringResource(Res.string.data_passed_on))
                    Text(
                        model.passedOn.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    DataStorageDialog(component)
}

/**
 * "48 MB used by bitMessages", what it is made of and how much is free. Opens Storage, also before the sizes are known.
 */
@Composable
private fun UsageCard(usage: StorageUsage?, low: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(GroupedListDefaults.shape(index = 0, count = 1))
                .background(GroupedListDefaults.rowColor)
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = SettingsRowMinHeight)
                .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text =
                    usage?.let { stringResource(Res.string.data_used, bytesText(it.total)) }
                        ?: stringResource(Res.string.data_storage),
                style = MaterialTheme.typography.titleMedium,
            )
            if (usage != null) {
                StorageBar(usage.kinds.mapValues { it.value.bytes }, usage.other, height = 12.dp)
                usage.free?.let { free ->
                    Text(
                        text = stringResource(if (low) Res.string.data_low else Res.string.data_free, bytesText(free)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (low) colors.error else colors.onSurfaceVariant,
                    )
                }
            }
        }
        SettingsChevron()
    }
}

@Composable
private fun DataStorageDialog(component: DataStorageComponent) {
    val dialogSlot by component.dialogSlot.subscribeAsState()
    when (val dialog = dialogSlot.child?.instance) {
        null -> Unit
        is Dialog.FileDownloadsChoice ->
            ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.data_files_title),
                description = stringResource(Res.string.data_files_body),
                optionLabel = {
                    stringResource(
                        when (it) {
                            FileDownloads.AfterTap -> Res.string.data_files_after_tap
                            FileDownloads.Verified -> Res.string.data_files_verified_option
                            FileDownloads.Known -> Res.string.data_files_known_option
                        },
                    )
                },
                optionDescription = {
                    stringResource(
                        when (it) {
                            FileDownloads.AfterTap -> Res.string.data_files_after_tap_body
                            FileDownloads.Verified -> Res.string.data_files_verified_body
                            FileDownloads.Known -> Res.string.data_files_known_body
                        },
                    )
                },
            )
        is Dialog.KeepingChoice ->
            ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.data_keep_title),
                description = stringResource(Res.string.data_keep_body),
                optionLabel = { keepingLabel(it) },
            )
        is Dialog.LiveHistoryChoice ->
            ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.settings_live_history),
                optionLabel = { liveHistoryLabel(it) },
            )
    }
}

@Composable
private fun keepingLabel(value: MediaKeeping): String =
    stringResource(
        when (value) {
            MediaKeeping.Forever -> Res.string.data_keep_forever
            MediaKeeping.Month -> Res.string.data_keep_month
            MediaKeeping.Week -> Res.string.data_keep_week
            MediaKeeping.ThreeDays -> Res.string.data_keep_three_days
        },
    )

/** The row's value and the dialog's options read the same. */
@Composable
private fun liveHistoryLabel(value: LiveHistory): String =
    stringResource(
        when (value) {
            LiveHistory.ClearOnLeave -> Res.string.settings_live_clear
            LiveHistory.OneDay -> Res.string.data_live_day
        },
    )

@Preview
@Composable
private fun DataStorageLightPreview() {
    AppTheme(darkTheme = false) { DataStorageContent(PreviewDataStorageComponent()) }
}

@Preview
@Composable
private fun DataStorageDarkPreview() {
    AppTheme(darkTheme = true) { DataStorageContent(PreviewDataStorageComponent(PreviewDataStorageComponent.Low)) }
}

@Preview
@Composable
private fun DataStorageKeepingPreview() {
    AppTheme(darkTheme = false) {
        DataStorageContent(PreviewDataStorageComponent(dialog = PreviewDataStorageComponent.DialogKind.Keeping))
    }
}
