package com.yet1other.bit.ui.screens.tab.settings.page.data.storage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.page.data.storage.PreviewStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Kind
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.LargeChat
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Usage
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.data_low
import com.yet1other.bit.resources.data_storage
import com.yet1other.bit.resources.data_used
import com.yet1other.bit.resources.ic_sd_card_alert
import com.yet1other.bit.resources.storage_choose
import com.yet1other.bit.resources.storage_clear
import com.yet1other.bit.resources.storage_clear_action
import com.yet1other.bit.resources.storage_clear_body
import com.yet1other.bit.resources.storage_clear_saved
import com.yet1other.bit.resources.storage_clear_stays
import com.yet1other.bit.resources.storage_clear_title
import com.yet1other.bit.resources.storage_cleared
import com.yet1other.bit.resources.storage_cleared_partly
import com.yet1other.bit.resources.storage_clearing
import com.yet1other.bit.resources.storage_count_files
import com.yet1other.bit.resources.storage_count_photos
import com.yet1other.bit.resources.storage_count_voice
import com.yet1other.bit.resources.storage_empty
import com.yet1other.bit.resources.storage_files
import com.yet1other.bit.resources.storage_free
import com.yet1other.bit.resources.storage_largest
import com.yet1other.bit.resources.storage_low_body
import com.yet1other.bit.resources.storage_not_cleared
import com.yet1other.bit.resources.storage_nothing_left
import com.yet1other.bit.resources.storage_on_phone
import com.yet1other.bit.resources.storage_open_chat
import com.yet1other.bit.resources.storage_photos
import com.yet1other.bit.resources.storage_saved
import com.yet1other.bit.resources.storage_saved_summary
import com.yet1other.bit.resources.storage_stays
import com.yet1other.bit.resources.storage_text
import com.yet1other.bit.resources.storage_text_summary
import com.yet1other.bit.resources.storage_unreadable
import com.yet1other.bit.resources.storage_used
import com.yet1other.bit.resources.storage_used_label
import com.yet1other.bit.resources.storage_voice
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.TextBesideButton
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.component.bytesString
import com.yet1other.bit.ui.screens.chat.component.bytesText
import com.yet1other.bit.ui.screens.tab.settings.component.ChatTitleAvatar
import com.yet1other.bit.ui.screens.tab.settings.component.ChatTitleLine
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsLazyPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPersonRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsWarning
import com.yet1other.bit.ui.screens.tab.settings.component.chatTitleText
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Storage (Storage7 board, ADR-063): what is used and free, the kinds to clear and the largest chats, with Clear at the
 * bottom.
 */
@Composable
internal fun StorageContent(component: StorageComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val usage = model.usage
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collectLatest { notice ->
            val text =
                when (notice) {
                    is Notice.Cleared -> getString(Res.string.storage_cleared, bytesString(notice.bytes))
                    is Notice.Partly -> getString(Res.string.storage_cleared_partly, bytesString(notice.bytes))
                    Notice.NotCleared -> getString(Res.string.storage_not_cleared)
                    Notice.NothingLeft -> getString(Res.string.storage_nothing_left)
                }
            snackbars.showSnackbar(
                text,
                duration = if (notice is Notice.Partly) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        }
    }
    // The end of the list stays above the button, whatever its height is.
    var dock by remember { mutableIntStateOf(0) }

    Box(modifier) {
        SettingsLazyPage(stringResource(Res.string.data_storage), component::onBackClicked) {
            when {
                usage != null -> storage(usage, clearing = model.clearing, component)
                model.unreadable ->
                    item(key = "unreadable", contentType = "note") {
                        StorageNote(stringResource(Res.string.storage_unreadable))
                    }
            }
            item(key = "dock", contentType = "dock") {
                Spacer(Modifier.height(with(LocalDensity.current) { dock.toDp() }))
            }
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            SnackbarHost(
                snackbars,
                if (dock > 0) Modifier
                else
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ),
            )
            if (usage?.canClear == true || model.clearing) {
                ClearButton(
                    usage?.clearable ?: 0,
                    model.clearing,
                    component::onClearClicked,
                    Modifier.onSizeChanged { dock = it.height },
                )
            } else {
                dock = 0
            }
        }
    }

    val dialogSlot by component.dialogSlot.subscribeAsState()
    when (val dialog = dialogSlot.child?.instance) {
        null -> Unit
        is Dialog.Clear -> ClearDialog(dialog, component::onClearConfirmed, component::onDialogDismissed)
    }
}

private fun LazyListScope.storage(usage: Usage, clearing: Boolean, component: StorageComponent) {
    if (usage.low) {
        item(key = "low", contentType = "warning") {
            SettingsWarning(
                icon = painterResource(Res.drawable.ic_sd_card_alert),
                title = stringResource(Res.string.data_low, bytesText(usage.free ?: 0)),
                text = stringResource(Res.string.storage_low_body, bytesText(usage.total)),
            )
        }
    }
    item(key = "summary", contentType = "summary") { Summary(usage) }
    if (usage.kinds.isEmpty())
        item(key = "empty", contentType = "note") { StorageNote(stringResource(Res.string.storage_empty)) }

    item(key = "kinds", contentType = "header") {
        Header(stringResource(if (usage.canClear) Res.string.storage_choose else Res.string.storage_on_phone))
    }
    val count = usage.kinds.size + 1
    // The names stand under each other, with a tick before them or not.
    val start = if (usage.canClear) TickSpace else 0.dp
    usage.kinds.forEachIndexed { index, kind ->
        item(key = kind.kind.name, contentType = "kind") {
            KindRow(
                index,
                count,
                kind,
                start,
                enabled = !clearing,
                onClick = { component.onKindClicked(kind.kind) },
                Modifier.animateItem(),
            )
        }
    }
    item(key = "other", contentType = "kind") {
        AmountRow(
            index = count - 1,
            count = count,
            color = storageColor(null),
            label = stringResource(Res.string.storage_text),
            bytes = usage.other,
            summary = stringResource(Res.string.storage_text_summary),
            modifier = Modifier.animateItem(),
            start = start,
        )
    }

    if (usage.chats.isEmpty()) return
    item(key = "chats", contentType = "header") {
        Header(stringResource(Res.string.storage_largest), Modifier.padding(top = 16.dp))
    }
    usage.chats.forEachIndexed { index, chat ->
        item(key = chat.chat.value, contentType = "chat") {
            Box(Modifier.animateItem().padding(bottom = GroupedListDefaults.Gap)) {
                ChatRow(index, usage.chats.size, chat) { component.onChatClicked(chat.chat) }
            }
        }
    }
}

/** 20 of the tick and 16 to the name. */
private val TickSpace = 36.dp

/** "48 MB" large, and what is free under it; the number counts down when something was cleared. */
@Composable
private fun Summary(usage: Usage) {
    val total by animateFloatAsState(usage.total.toFloat(), rememberAppMotion().defaultSpatial())
    val used = bytesText(usage.total)
    val free = usage.free?.let { bytesText(it) }
    val label =
        if (free != null) stringResource(Res.string.storage_used_label, used, free)
        else stringResource(Res.string.data_used, used)
    Column(
        modifier =
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp).clearAndSetSemantics {
                contentDescription = label
            },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(bytesText(total.toLong()), style = MaterialTheme.typography.displaySmall)
            Text(
                text =
                    if (free != null) stringResource(Res.string.storage_free, free)
                    else stringResource(Res.string.storage_used),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StorageBar(usage.kinds.associate { it.kind to it.bytes }, usage.other, height = 24.dp)
    }
}

@Composable
private fun Header(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun StorageNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
    )
}

/** A kind with its tick. One of which nothing can go now has none, and says why. */
@Composable
private fun KindRow(
    index: Int,
    count: Int,
    kind: Kind,
    start: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val staying = kind.bytes - kind.clearable
    val lines =
        listOfNotNull(
            stringResource(Res.string.storage_saved_summary).takeIf { kind.kind == StoredKind.Saved },
            if (staying > 0) stringResource(Res.string.storage_stays, bytesText(staying)) else null,
        )
    val canGo = kind.clearable > 0
    AmountRow(
        index = index,
        count = count,
        color = storageColor(kind.kind),
        label =
            stringResource(
                when (kind.kind) {
                    StoredKind.Photos -> Res.string.storage_photos
                    StoredKind.Voice -> Res.string.storage_voice
                    StoredKind.Files -> Res.string.storage_files
                    StoredKind.Saved -> Res.string.storage_saved
                },
            ),
        bytes = kind.bytes,
        summary = lines.takeIf { it.isNotEmpty() }?.joinToString("\n"),
        modifier = modifier,
        onClickModifier =
            if (canGo) Modifier.toggleable(kind.ticked, enabled = enabled, role = Role.Checkbox) { onClick() }
            else Modifier,
        start = if (canGo) 0.dp else start,
        tick =
            if (canGo) {
                { Checkbox(checked = kind.ticked, onCheckedChange = null, modifier = Modifier.size(20.dp)) }
            } else {
                null
            },
    )
}

@Composable
private fun AmountRow(
    index: Int,
    count: Int,
    color: Color,
    label: String,
    bytes: Long,
    summary: String?,
    modifier: Modifier = Modifier,
    onClickModifier: Modifier = Modifier,
    start: Dp = 0.dp,
    tick: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .padding(bottom = GroupedListDefaults.Gap)
                .fillMaxWidth()
                .clip(GroupedListDefaults.shape(index, count))
                .background(GroupedListDefaults.rowColor)
                .then(onClickModifier)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = 56.dp)
                .padding(start = 16.dp + start, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tick?.invoke()
        Column(Modifier.weight(1f)) {
            TextBesideButton(minTextWidth = Dp.Infinity, gapUnder = 0.dp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).background(color, CircleShape))
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
                Text(bytesText(bytes), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (summary != null)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChatRow(index: Int, count: Int, chat: LargeChat, onClick: () -> Unit) {
    val parts =
        listOfNotNull(
            chat.photos.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.storage_count_photos, it, it) },
            chat.voice.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.storage_count_voice, it, it) },
            chat.files.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.storage_count_files, it, it) },
        )
    SettingsPersonRow(
        index = index,
        count = count,
        avatar = { ChatTitleAvatar(chat.title, chat.avatar) },
        onClick = onClick,
        onClickLabel = stringResource(Res.string.storage_open_chat, chatTitleText(chat.title)),
        summary = parts.joinToString(", ").ifEmpty { null },
    ) {
        TextBesideButton(minTextWidth = Dp.Infinity, gapUnder = 0.dp) {
            ChatTitleLine(chat.title)
            Text(
                bytesText(chat.bytes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Clear 41 MB" over the end of the list; without a tick it says what to do and is off. */
@Composable
private fun ClearButton(bytes: Long, clearing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val page = GroupedListDefaults.pageColor
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.3f to page))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Button(
            onClick = onClick,
            shapes = settingsButtonShapes(ButtonDefaults.MediumContainerHeight),
            enabled = bytes > 0 && !clearing,
            modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
        ) {
            Text(
                when {
                    clearing -> stringResource(Res.string.storage_clearing)
                    bytes > 0 -> stringResource(Res.string.storage_clear, bytesText(bytes))
                    else -> stringResource(Res.string.storage_choose)
                },
            )
        }
    }
}

@Composable
private fun ClearDialog(dialog: Dialog.Clear, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.storage_clear_title, bytesText(dialog.bytes))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.storage_clear_body))
                Text(
                    stringResource(
                        if (dialog.savedToo) Res.string.storage_clear_saved else Res.string.storage_clear_stays,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = settingsButtonShapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(Res.string.storage_clear_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Preview
@Composable
private fun StorageLightPreview() {
    AppTheme(darkTheme = false) { StorageContent(PreviewStorageComponent()) }
}

@Preview
@Composable
private fun StorageLowDarkPreview() {
    AppTheme(darkTheme = true) { StorageContent(PreviewStorageComponent(PreviewStorageComponent.Low)) }
}

@Preview
@Composable
private fun StorageEmptyPreview() {
    AppTheme(darkTheme = false) { StorageContent(PreviewStorageComponent(PreviewStorageComponent.Empty)) }
}

@Preview
@Composable
private fun StorageClearPreview() {
    AppTheme(darkTheme = false) {
        StorageContent(PreviewStorageComponent(PreviewStorageComponent.WithSaved, dialog = true))
    }
}
