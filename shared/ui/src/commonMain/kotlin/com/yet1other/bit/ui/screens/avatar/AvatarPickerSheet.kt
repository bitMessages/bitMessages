package com.yet1other.bit.ui.screens.avatar

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Owner
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.avatar.kind
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.AvatarEmoji
import com.yet1other.bit.resources.AvatarPalette
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_save
import com.yet1other.bit.resources.avatar_back_label
import com.yet1other.bit.resources.avatar_caption_chosen
import com.yet1other.bit.resources.avatar_caption_default
import com.yet1other.bit.resources.avatar_close_label
import com.yet1other.bit.resources.avatar_color
import com.yet1other.bit.resources.avatar_color_names
import com.yet1other.bit.resources.avatar_emoji_label
import com.yet1other.bit.resources.avatar_group_caption_chosen
import com.yet1other.bit.resources.avatar_group_caption_default
import com.yet1other.bit.resources.avatar_group_caption_new
import com.yet1other.bit.resources.avatar_group_letter_text
import com.yet1other.bit.resources.avatar_group_preview_label
import com.yet1other.bit.resources.avatar_group_title
import com.yet1other.bit.resources.avatar_kind_emoji
import com.yet1other.bit.resources.avatar_kind_letter
import com.yet1other.bit.resources.avatar_kind_shapes
import com.yet1other.bit.resources.avatar_letter_label
import com.yet1other.bit.resources.avatar_letter_text
import com.yet1other.bit.resources.avatar_preview_label
import com.yet1other.bit.resources.avatar_shape_names
import com.yet1other.bit.resources.avatar_shuffle
import com.yet1other.bit.resources.avatar_title
import com.yet1other.bit.resources.avatar_use_default
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_check
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_shuffle
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/**
 * Choose an avatar (AvatarPicker.dc.html): the preview with Shuffle, the kind, the 28 colours and the pictures of the
 * kind in the chosen colour, over Use default and Save. Settings and the first launch show it from their own sheet
 * slot.
 */
@Composable
internal fun AvatarPickerSheet(component: AvatarPickerComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed, dragHandle = null) {
        AvatarPickerBody(component)
    }
}

/** The picker as a step of another sheet: it fills it, and its first button leads back. */
@Composable internal fun AvatarPickerStep(component: AvatarPickerComponent) = AvatarPickerBody(component, isStep = true)

/** What stands over the pictures stays in view when there is room for a few rows under it; else all of it scrolls. */
@Composable
private fun AvatarPickerBody(component: AvatarPickerComponent, isStep: Boolean = false) {
    val model by component.model.subscribeAsState()
    val title = stringResource(if (model.owner == Owner.You) Res.string.avatar_title else Res.string.avatar_group_title)
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        val pinned = maxHeight >= PinnedMinHeight && !isLargeText
        Column {
            TopRow(title, isStep, component::onDismissed)
            if (pinned) Choices(model, component, Modifier.padding(horizontal = ContentPadding))
            // Pinned, the grid holds only pictures: it opens on the chosen one, and Shuffle brings the next one into
            // view.
            val grid = rememberPictureGridState(model.avatar.takeIf { pinned })
            PictureGrid(model, component, grid, Modifier.weight(1f, fill = isStep)) {
                if (!pinned) item(key = "choices", span = { GridItemSpan(maxLineSpan) }) { Choices(model, component) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Footer(component)
        }
    }
}

@Composable
private fun TopRow(title: String, isStep: Boolean, onClose: () -> Unit) {
    val closeLabel = stringResource(if (isStep) Res.string.avatar_back_label else Res.string.avatar_close_label)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (isStep) 56.dp else 64.dp).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(AppTokens.Size.touchTarget)) {
            Icon(
                painterResource(if (isStep) Res.drawable.ic_arrow_back else Res.drawable.ic_close),
                contentDescription = closeLabel,
            )
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
    }
}

/** The preview, the kind and the colour. */
@Composable
private fun Choices(
    model: AvatarPickerComponent.Model,
    component: AvatarPickerComponent,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PreviewRow(model, component::onShuffleClicked)
        KindButtons(model.avatar.kind, component::onKindClicked)
        ColorSection(model.avatar.color, component::onColorClicked)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun ColumnScope.PreviewRow(model: AvatarPickerComponent.Model, onShuffle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = avatarLabel(model.avatar, model.initial, model.owner)
    Column(
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            // Said again after each change, so Shuffle and the grid tell what they did.
            modifier =
                Modifier.size(136.dp).background(colors.surfaceContainerHigh, CircleShape).semantics {
                    contentDescription = label
                    liveRegion = LiveRegionMode.Polite
                },
            contentAlignment = Alignment.Center,
        ) {
            PeerAvatar(model.avatar, model.initial, 120.dp)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (model.nickname.isNotBlank()) {
                Text(
                    text = model.nickname,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text =
                    stringResource(
                        when (model.owner) {
                            Owner.You ->
                                if (model.isDefault) Res.string.avatar_caption_default
                                else Res.string.avatar_caption_chosen
                            Owner.NewGroup -> Res.string.avatar_group_caption_new
                            Owner.Group ->
                                if (model.isDefault) Res.string.avatar_group_caption_default
                                else Res.string.avatar_group_caption_chosen
                        },
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        FilledTonalButton(
            onClick = onShuffle,
            shapes = settingsButtonShapes(),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true),
        ) {
            Icon(painterResource(Res.drawable.ic_shuffle), null, Modifier.size(ButtonDefaults.SmallIconSize))
            Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)))
            Text(stringResource(Res.string.avatar_shuffle))
        }
    }
}

/** "Your avatar: Ghost, sky blue". */
@Composable
internal fun avatarLabel(avatar: Avatar, initial: String, owner: Owner = Owner.You): String {
    val colorName = stringArrayResource(Res.array.avatar_color_names)[avatar.color].lowercase()
    return stringResource(
        if (owner == Owner.You) Res.string.avatar_preview_label else Res.string.avatar_group_preview_label,
        pictureName(avatar, initial),
        colorName,
    )
}

/** What the picture is called, without its colour. */
@Composable
private fun pictureName(avatar: Avatar, initial: String): String =
    when (avatar) {
        is Avatar.Shape -> stringArrayResource(Res.array.avatar_shape_names)[avatar.index]
        is Avatar.Emoji -> stringResource(Res.string.avatar_emoji_label, AvatarEmoji.all[avatar.index])
        is Avatar.Letter -> stringResource(Res.string.avatar_letter_label, initial)
    }

@Composable
private fun KindButtons(selected: Kind, onSelected: (Kind) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Kind.entries.forEachIndexed { index, kind ->
            SegmentedButton(
                selected = kind == selected,
                onClick = { onSelected(kind) },
                shape = SegmentedButtonDefaults.itemShape(index, Kind.entries.size),
                icon = {
                    SegmentedButtonDefaults.Icon(
                        active = kind == selected,
                        activeContent = {
                            Icon(
                                painterResource(Res.drawable.ic_check),
                                null,
                                Modifier.size(SegmentedButtonDefaults.IconSize),
                            )
                        },
                    )
                },
                label = { Text(stringResource(kind.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

private val Kind.label: StringResource
    get() =
        when (this) {
            Kind.Shape -> Res.string.avatar_kind_shapes
            Kind.Emoji -> Res.string.avatar_kind_emoji
            Kind.Letter -> Res.string.avatar_kind_letter
        }

/** "Colour" with the name of the chosen one, and the 28 colours in two rows that scroll sideways. */
@Composable
private fun ColorSection(selected: Int, onSelected: (Int) -> Unit) {
    val names = stringArrayResource(Res.array.avatar_color_names)
    val header = stringResource(Res.string.avatar_color)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                header,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                names[selected],
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberSwatchScroll(selected)).selectableGroup().semantics {
                contentDescription = header
            },
        ) {
            SwatchOrder.chunked(2).forEach { pair ->
                Column {
                    pair.forEach { color ->
                        Choice(
                            selected = color == selected,
                            label = names[color],
                            size = AppTokens.Size.touchTarget,
                            circle = SwatchSize,
                            onClick = { onSelected(color) },
                        ) {
                            Swatch(color, checked = color == selected)
                        }
                    }
                }
            }
        }
    }
}

/** Opens with the [selected] colour in view, and brings the next one into view after Shuffle and Use default. */
@Composable
private fun rememberSwatchScroll(selected: Int): ScrollState {
    val column = with(LocalDensity.current) { AppTokens.Size.touchTarget.roundToPx() }
    val start = SwatchOrder.indexOf(selected) / 2 * column
    val state = rememberScrollState(initial = (start - 3 * column).coerceAtLeast(0))
    LaunchedEffect(state, start) {
        val room = state.viewportSize - column
        when {
            room <= 0 -> Unit // Not laid out yet.
            start < state.value -> state.scrollTo(start)
            start > state.value + room -> state.scrollTo(start - room)
        }
    }
    return state
}

@Composable
private fun BoxScope.Swatch(color: Int, checked: Boolean) {
    val colors = AvatarPalette.colors[color]
    Box(
        modifier =
            Modifier.matchParentSize()
                .background(colors.container, CircleShape)
                .border(1.dp, if (colors.deep) Color.Transparent else Color.Black.copy(alpha = 0.06f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                painterResource(Res.drawable.ic_check),
                null,
                Modifier.size(AppTokens.Size.iconMedium),
                tint = colors.onContainer,
            )
        }
    }
}

/**
 * The scroll of the pictures, one per kind. It follows [avatar]; null: it starts at the top and stays where it is put.
 */
@Composable
private fun rememberPictureGridState(avatar: Avatar?): LazyGridState {
    val picture =
        when (avatar) {
            is Avatar.Shape -> avatar.index
            is Avatar.Emoji -> avatar.index
            is Avatar.Letter,
            null -> 0
        }
    val state = key(avatar?.kind) { rememberLazyGridState(initialFirstVisibleItemIndex = picture) }
    LaunchedEffect(state, picture) {
        val shown = state.layoutInfo.visibleItemsInfo
        if (avatar != null && shown.isNotEmpty() && shown.none { it.index == picture }) state.scrollToItem(picture)
    }
    return state
}

/**
 * The shapes or the emoji on the chosen colour; for the letter, how it works. [header] comes first and scrolls along.
 */
@Composable
private fun PictureGrid(
    model: AvatarPickerComponent.Model,
    component: AvatarPickerComponent,
    state: LazyGridState,
    modifier: Modifier = Modifier,
    header: LazyGridScope.() -> Unit,
) {
    val avatar = model.avatar
    val shapeNames = stringArrayResource(Res.array.avatar_shape_names)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CellSize),
        modifier = modifier.fillMaxWidth().selectableGroup(),
        state = state,
        contentPadding = PaddingValues(ContentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        header()
        when (avatar) {
            is Avatar.Shape ->
                items(Avatar.SHAPES, key = { it }, contentType = { Kind.Shape }) { index ->
                    PictureCell(Avatar.Shape(index, avatar.color), index == avatar.index, shapeNames[index]) {
                        component.onPictureClicked(index)
                    }
                }
            is Avatar.Emoji ->
                items(Avatar.EMOJI, key = { it }, contentType = { Kind.Emoji }) { index ->
                    val label = stringResource(Res.string.avatar_emoji_label, AvatarEmoji.all[index])
                    PictureCell(Avatar.Emoji(index, avatar.color), index == avatar.index, label) {
                        component.onPictureClicked(index)
                    }
                }
            is Avatar.Letter -> item(key = "letter", span = { GridItemSpan(maxLineSpan) }) { LetterNote(model) }
        }
    }
}

@Composable
private fun PictureCell(avatar: Avatar, selected: Boolean, label: String, onClick: () -> Unit) {
    // The cell is as wide as the column; its touch target stays a square in the middle.
    Box(contentAlignment = Alignment.Center) {
        Choice(selected, label, size = CellSize, circle = CellAvatarSize, onClick = onClick) {
            PeerAvatar(avatar, initial = "", size = CellAvatarSize)
        }
    }
}

/** A round choice: a [size] touch target around a [circle], ringed in the primary colour when [selected]. */
@Composable
private fun Choice(
    selected: Boolean,
    label: String,
    size: Dp,
    circle: Dp,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            Modifier.size(size)
                .focusRing(focused, CircleShape, primary, offset = 0.dp)
                .clip(CircleShape)
                .selectable(
                    selected = selected,
                    interactionSource = interactions,
                    indication = ripple(),
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(circle).focusRing(selected, CircleShape, primary, width = 2.dp, offset = 2.dp),
            content = content,
        )
    }
}

/** The letter has nothing to pick but its colour. */
@Composable
private fun LetterNote(model: AvatarPickerComponent.Model) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text =
                stringResource(
                    if (model.owner == Owner.You) Res.string.avatar_letter_text
                    else Res.string.avatar_group_letter_text,
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LetterSampleColors.forEach { PeerAvatar(Avatar.Letter(it), model.initial, AvatarSize.Medium) }
        }
    }
}

@Composable
private fun Footer(component: AvatarPickerComponent) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = component::onUseDefaultClicked, shapes = settingsButtonShapes()) {
            Text(stringResource(Res.string.avatar_use_default))
        }
        Button(onClick = component::onSaveClicked, shapes = settingsButtonShapes()) {
            Text(stringResource(Res.string.action_save))
        }
    }
}

/** Less than this leaves under two rows of pictures below the pinned part. */
private val PinnedMinHeight = 680.dp
private val ContentPadding = 16.dp
private val CellSize = 52.dp

/** 46 dp in the design; 44 dp keeps the ring of the chosen one inside its cell. */
private val CellAvatarSize = 44.dp

/** 32 dp in the design; a little larger in the 48 dp touch target it needs. */
private val SwatchSize = 36.dp

/** Pairs of the two rows, by hue; the neutral colours stand between the soft and the deep ones and at the end. */
private val SwatchOrder =
    listOf(0, 20, 1, 2, 21, 3, 4, 22, 5, 6, 23, 7, 16, 17, 8, 24, 9, 10, 25, 11, 12, 26, 13, 14, 27, 15, 18, 19)

private val LetterSampleColors = listOf(0, 21, 3, 9, 26, 18)

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun AvatarPickerPreviewFrame(dark: Boolean, avatar: Avatar) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AvatarPickerBody(PreviewAvatarPickerComponent(avatar, default = Avatar.Shape(index = 57, color = 6)))
        }
    }
}

@Preview
@Composable
private fun AvatarPickerShapesPreview() = AvatarPickerPreviewFrame(dark = false, Avatar.Shape(index = 57, color = 6))

@Preview
@Composable
private fun AvatarPickerEmojiDarkPreview() = AvatarPickerPreviewFrame(dark = true, Avatar.Emoji(index = 5, color = 9))

@Preview
@Composable
private fun AvatarPickerLetterPreview() = AvatarPickerPreviewFrame(dark = false, Avatar.Letter(color = 26))

@Preview
@Composable
private fun AvatarPickerGroupPreview() {
    AppTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AvatarPickerStep(
                PreviewAvatarPickerComponent(Avatar.Letter(color = 9), nickname = "Camp B", owner = Owner.NewGroup),
            )
        }
    }
}
