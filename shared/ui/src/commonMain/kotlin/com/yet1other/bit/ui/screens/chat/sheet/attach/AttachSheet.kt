package com.yet1other.bit.ui.screens.chat.sheet.attach

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.Access
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.OriginalQuality
import com.yet1other.bit.feature.chat.sheet.attach.PreviewAttachComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.IdentityColors
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.screens.chat.sheet.sheetButtonShapes
import com.yet1other.bit.ui.screens.chat.sheet.sheetBytes
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Attach photos or files (Attach.dc.html, Attach-states): "Recent" with the Gallery and Files chips, the files note,
 * the partial-access and Bluetooth-only notices, the recent photos as a 3-column grid with selection numbers (or the
 * allow-access state), the Original quality switch, then "2 selected" and "Send 2 · 1.4 MB".
 *
 * Photos show their identity-colour placeholder until the library loads them (M7). The Bluetooth notice does not name
 * the peer: the Model has no name.
 */
@Composable
internal fun AttachSheet(component: AttachComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed) {
        AttachBody(component)
    }
}

@Composable
private fun AttachBody(component: AttachComponent) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.chatsheet_attach_title)
    val showGrid = model.access !is Access.None
    Column(
        modifier =
            Modifier.fillMaxWidth().semantics { paneTitle = title }.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Header(onGallery = component::onGalleryClicked, onFiles = component::onFilesClicked)
        Notice(
            icon = Res.drawable.ic_description,
            text = stringResource(Res.string.chatsheet_attach_files_note),
            small = true,
        )
        when (val access = model.access) {
            is Access.Partial ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Notice(
                        icon = Res.drawable.ic_info,
                        text = pluralStringResource(Res.plurals.chatsheet_attach_partial, access.count, access.count),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = component::onManageClicked,
                        shapes = sheetButtonShapes(ButtonDefaults.MinHeight),
                    ) {
                        Text(stringResource(Res.string.chatsheet_attach_manage))
                    }
                }
            else -> Unit
        }
        if (model.bluetoothOnly && showGrid) {
            Notice(icon = Res.drawable.ic_bluetooth, text = stringResource(Res.string.chatsheet_attach_bluetooth_only))
        }
        if (showGrid) {
            PhotoGrid(
                photos = model.photos,
                onClick = component::onPhotoClicked,
                modifier = Modifier.weight(1f, fill = false),
            )
            OriginalQualityRow(model.originalQuality, onClick = component::onOriginalQualityClicked)
            Footer(model, onSend = component::onSendClicked)
        } else {
            NoAccess(onGallery = component::onGalleryClicked, onAllow = component::onAllowAccessClicked)
        }
    }
}

/** "Recent" (title-large, heading) with the Gallery and Files assist chips; the chips wrap at large text. */
@Composable
private fun Header(onGallery: () -> Unit, onFiles: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.chatsheet_attach_recent),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).align(Alignment.CenterVertically).semantics { heading() },
        )
        HeaderChip(
            Res.drawable.ic_photo_library,
            stringResource(Res.string.chatsheet_attach_gallery),
            onGallery,
            Modifier.align(Alignment.CenterVertically),
        )
        HeaderChip(
            Res.drawable.ic_folder,
            stringResource(Res.string.chatsheet_attach_files),
            onFiles,
            Modifier.align(Alignment.CenterVertically),
        )
    }
}

@Composable
private fun HeaderChip(icon: DrawableResource, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
        leadingIcon = {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.iconMedium))
        },
    )
}

/** A 20 dp icon and on-surface-variant text: the files note (body-small) and the access and Bluetooth notices. */
@Composable
private fun Notice(icon: DrawableResource, text: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
        Text(
            text = text,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Three columns of square tiles, 2 dp gaps, medium corners on the grid. */
@Composable
private fun PhotoGrid(photos: List<AttachComponent.Photo>, onClick: (Int) -> Unit, modifier: Modifier = Modifier) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(AppTokens.Corner.medium)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(photos) { index, photo -> PhotoTile(photo, onClick = { onClick(index) }) }
    }
}

/**
 * A photo: its placeholder colour, and a 28 dp selection dot at the top end with a 2 dp ring (surface when free,
 * primary filled with the number when selected). A checkbox for screen readers: "Photo, 800 KB, selected 1".
 */
@Composable
private fun PhotoTile(photo: AttachComponent.Photo, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val size = sheetBytes(photo.bytes)
    val number = photo.number
    val label =
        if (number != null) {
            stringResource(Res.string.chatsheet_attach_photo_selected, size, number)
        } else {
            stringResource(Res.string.chatsheet_attach_photo, size)
        }
    Box(
        modifier =
            Modifier.aspectRatio(1f)
                .focusRing(focused, RectangleShape, colors.primary)
                .background(IdentityColors.of(photo.placeholder, LocalDarkTheme.current).container)
                .toggleable(
                    value = number != null,
                    interactionSource = interactions,
                    indication = ripple(),
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .clearAndSetSemantics { contentDescription = label },
    ) {
        Box(
            modifier =
                Modifier.align(Alignment.TopEnd)
                    .padding(6.dp)
                    .sizeIn(minWidth = 28.dp, minHeight = 28.dp)
                    .clip(CircleShape)
                    .background(if (number != null) colors.primary else Color.Transparent)
                    .border(2.dp, if (number != null) colors.primary else colors.surface, CircleShape)
                    .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (number != null) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onPrimary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Original quality: high_quality icon, title and the line under it, a switch. The whole row toggles; with only
 * Bluetooth it is disabled at 38 % ("Needs fast transfer").
 */
@Composable
private fun OriginalQualityRow(quality: OriginalQuality, onClick: () -> Unit) {
    val enabled = quality != OriginalQuality.NeedsFastTransfer
    val on = quality == OriginalQuality.On
    val contentAlpha = if (enabled) 1f else AppTokens.Opacity.disabledContent
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = { onClick() }),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_high_quality),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon).alpha(contentAlpha),
        )
        Column(Modifier.weight(1f).alpha(contentAlpha)) {
            Text(stringResource(Res.string.chatsheet_attach_original), style = MaterialTheme.typography.bodyLarge)
            Text(
                text =
                    stringResource(
                        when (quality) {
                            OriginalQuality.Off -> Res.string.chatsheet_attach_original_off
                            OriginalQuality.On -> Res.string.chatsheet_attach_original_on
                            OriginalQuality.NeedsFastTransfer -> Res.string.chatsheet_attach_original_needs_fast
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/** "2 selected" / "Select photos" and the Send button ("Send 2 · 1.4 MB", spoken "Send 2, 1.4 MB"). */
@Composable
private fun Footer(model: AttachComponent.Model, onSend: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text =
                if (model.selected > 0) {
                    pluralStringResource(Res.plurals.chatsheet_attach_selected, model.selected, model.selected)
                } else {
                    stringResource(Res.string.chatsheet_attach_select)
                },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
        )
        val size = sheetBytes(model.totalBytes)
        val shown =
            if (model.selected > 0) stringResource(Res.string.chatsheet_attach_send_count, model.selected, size)
            else stringResource(Res.string.chatsheet_attach_send)
        val spoken =
            if (model.selected > 0) stringResource(Res.string.chatsheet_attach_send_count_a11y, model.selected, size)
            else shown
        Button(
            onClick = onSend,
            shapes = sheetButtonShapes(ButtonDefaults.MinHeight),
            enabled = model.canSend,
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true),
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_send),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)),
            )
            Box(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)))
            Text(shown, modifier = Modifier.clearAndSetSemantics { contentDescription = spoken })
        }
    }
}

/** No access: photo_library, "Allow access to your photos", the line, then Choose from gallery and Allow access. */
@Composable
private fun NoAccess(onGallery: () -> Unit, onAllow: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_photo_library),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconLarge),
        )
        Text(
            text = stringResource(Res.string.chatsheet_attach_none_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(Res.string.chatsheet_attach_none_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onGallery, shapes = sheetButtonShapes(ButtonDefaults.MinHeight)) {
                Text(stringResource(Res.string.chatsheet_attach_choose))
            }
            Button(onClick = onAllow, shapes = sheetButtonShapes(ButtonDefaults.MinHeight)) {
                Text(stringResource(Res.string.chatsheet_attach_allow))
            }
        }
    }
}

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun AttachPreviewFrame(dark: Boolean, mode: PreviewAttachComponent.Mode) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 28.dp)) { AttachBody(PreviewAttachComponent(mode = mode)) }
        }
    }
}

@Preview
@Composable
private fun AttachLightPreview() = AttachPreviewFrame(dark = false, mode = PreviewAttachComponent.Mode.Full)

@Preview
@Composable
private fun AttachDarkBluetoothPreview() =
    AttachPreviewFrame(dark = true, mode = PreviewAttachComponent.Mode.BluetoothOnly)

@Preview
@Composable
private fun AttachNoAccessPreview() = AttachPreviewFrame(dark = false, mode = PreviewAttachComponent.Mode.None)

@Preview
@Composable
private fun AttachPartialDarkPreview() = AttachPreviewFrame(dark = true, mode = PreviewAttachComponent.Mode.Partial)
