package com.yet1other.bit.ui.screens.tab.settings.page.chats

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.settings.LiveHistory
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.AutoDownload
import com.yet1other.bit.feature.tab.settings.page.chats.PreviewChatsAndMediaComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_download
import com.yet1other.bit.resources.ic_history
import com.yet1other.bit.resources.ic_outbox
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.settings_auto_all
import com.yet1other.bit.resources.settings_auto_all_summary
import com.yet1other.bit.resources.settings_auto_download
import com.yet1other.bit.resources.settings_auto_download_desc
import com.yet1other.bit.resources.settings_auto_never
import com.yet1other.bit.resources.settings_auto_photos
import com.yet1other.bit.resources.settings_auto_photos_summary
import com.yet1other.bit.resources.settings_chats_media
import com.yet1other.bit.resources.settings_days
import com.yet1other.bit.resources.settings_delivery_header
import com.yet1other.bit.resources.settings_group_history
import com.yet1other.bit.resources.settings_group_history_desc
import com.yet1other.bit.resources.settings_history_header
import com.yet1other.bit.resources.settings_hours
import com.yet1other.bit.resources.settings_keep_days
import com.yet1other.bit.resources.settings_live_clear
import com.yet1other.bit.resources.settings_live_history
import com.yet1other.bit.resources.settings_outbox_desc
import com.yet1other.bit.resources.settings_outbox_period
import com.yet1other.bit.resources.settings_outbox_summary
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.dialog.choice.ChoiceDialog
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 Chats and media: History (Group history, Live area history) and Delivery (Outbox period, Auto-download media).
 * Each row shows its value and opens a choice dialog (no chevron); a row whose Model field is null is not shown, nor a
 * section left empty. [showBack]: false when the page sits beside the settings list.
 */
@Composable
internal fun ChatsAndMediaContent(
    component: ChatsAndMediaComponent,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
) {
    val model by component.model.subscribeAsState()
    val rowModifier = Modifier.heightIn(min = SettingsRowMinHeight)

    SettingsPage(
        title = stringResource(Res.string.settings_chats_media),
        onBack = if (showBack) component::onBackClicked else null,
        modifier = modifier,
        notSaved = component.notSaved,
    ) {
        val groupHistory = model.groupHistory
        val historyCount = if (groupHistory != null) 2 else 1
        GroupedListSection(header = stringResource(Res.string.settings_history_header)) {
            if (groupHistory != null) {
                GroupedListItem(
                    index = 0,
                    count = historyCount,
                    onClick = component::onGroupHistoryClicked,
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_history)) },
                    supportingContent = {
                        val days = groupHistory.days
                        Text(pluralStringResource(Res.plurals.settings_keep_days, days, days))
                    },
                ) { Text(stringResource(Res.string.settings_group_history)) }
            }
            GroupedListItem(
                index = historyCount - 1,
                count = historyCount,
                onClick = component::onLiveHistoryClicked,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_public)) },
                supportingContent = { Text(liveHistoryLabel(model.liveHistory)) },
            ) { Text(stringResource(Res.string.settings_live_history)) }
        }

        val outboxPeriod = model.outboxPeriod
        val autoDownload = model.autoDownload
        val deliveryCount = listOfNotNull(outboxPeriod, autoDownload).size
        if (deliveryCount > 0) {
            GroupedListSection(header = stringResource(Res.string.settings_delivery_header)) {
                if (outboxPeriod != null) {
                    GroupedListItem(
                        index = 0,
                        count = deliveryCount,
                        onClick = component::onOutboxPeriodClicked,
                        modifier = rowModifier,
                        leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_outbox)) },
                        supportingContent = {
                            Text(stringResource(Res.string.settings_outbox_summary, outboxPeriod.hours))
                        },
                    ) { Text(stringResource(Res.string.settings_outbox_period)) }
                }
                if (autoDownload != null) {
                    GroupedListItem(
                        index = deliveryCount - 1,
                        count = deliveryCount,
                        onClick = component::onAutoDownloadClicked,
                        modifier = rowModifier,
                        leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_download)) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    when (autoDownload) {
                                        AutoDownload.PhotosAndFiles -> Res.string.settings_auto_all_summary
                                        AutoDownload.PhotosOnly -> Res.string.settings_auto_photos_summary
                                        AutoDownload.Never -> Res.string.settings_auto_never
                                    },
                                ),
                            )
                        },
                    ) { Text(stringResource(Res.string.settings_auto_download)) }
                }
            }
        }
    }

    val dialogSlot by component.dialogSlot.subscribeAsState()
    dialogSlot.child?.instance?.let { dialog ->
        when (dialog) {
            is ChatsAndMediaComponent.Dialog.GroupHistoryChoice -> ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.settings_group_history),
                description = stringResource(Res.string.settings_group_history_desc),
                optionLabel = { pluralStringResource(Res.plurals.settings_days, it.days, it.days) },
            )

            is ChatsAndMediaComponent.Dialog.LiveHistoryChoice -> ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.settings_live_history),
                optionLabel = { liveHistoryLabel(it) },
            )

            is ChatsAndMediaComponent.Dialog.OutboxPeriodChoice -> ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.settings_outbox_period),
                description = stringResource(Res.string.settings_outbox_desc),
                optionLabel = { stringResource(Res.string.settings_hours, it.hours) },
            )

            is ChatsAndMediaComponent.Dialog.AutoDownloadChoice -> ChoiceDialog(
                component = dialog.component,
                title = stringResource(Res.string.settings_auto_download),
                description = stringResource(Res.string.settings_auto_download_desc),
                optionLabel = {
                    stringResource(
                        when (it) {
                            AutoDownload.PhotosAndFiles -> Res.string.settings_auto_all
                            AutoDownload.PhotosOnly -> Res.string.settings_auto_photos
                            AutoDownload.Never -> Res.string.settings_auto_never
                        },
                    )
                },
            )
        }
    }
}

/** "Clear when I leave the area" or "Keep for 1 day": the row's summary and the dialog's options read the same. */
@Composable
private fun liveHistoryLabel(value: LiveHistory): String = when (value) {
    LiveHistory.ClearOnLeave -> stringResource(Res.string.settings_live_clear)
    LiveHistory.OneDay -> pluralStringResource(Res.plurals.settings_keep_days, 1, 1)
}

@Preview
@Composable
private fun ChatsAndMediaLightPreview() {
    AppTheme(darkTheme = false) { ChatsAndMediaContent(PreviewChatsAndMediaComponent()) }
}

@Preview
@Composable
private fun ChatsAndMediaDarkPreview() {
    AppTheme(darkTheme = true) { ChatsAndMediaContent(PreviewChatsAndMediaComponent()) }
}

@Preview
@Composable
private fun ChatsAndMediaOutboxDialogPreview() {
    AppTheme(darkTheme = false) {
        ChatsAndMediaContent(PreviewChatsAndMediaComponent(dialog = PreviewChatsAndMediaComponent.DialogKind.OutboxPeriod))
    }
}

/** What the app shows today: only the Live area history. */
@Preview
@Composable
private fun ChatsAndMediaLiveOnlyPreview() {
    AppTheme(darkTheme = false) {
        ChatsAndMediaContent(PreviewChatsAndMediaComponent(model = PreviewChatsAndMediaComponent.LiveOnly))
    }
}
