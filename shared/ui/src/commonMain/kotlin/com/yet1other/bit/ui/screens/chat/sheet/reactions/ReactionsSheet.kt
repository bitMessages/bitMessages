package com.yet1other.bit.ui.screens.chat.sheet.reactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sheet.reactions.PreviewReactionsComponent
import com.yet1other.bit.feature.chat.sheet.reactions.ReactionsComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.chat.sheet.SheetQuote
import com.yet1other.bit.ui.screens.chat.sheet.sheetButtonShapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Who reacted (Reactions-more, Chat.dc.html "reaction-sheet"): "7 reactions", the quoted message, then a row per person
 * (you first) with their emoji as chips. Your chips are secondary-container with a close icon and remove that reaction;
 * the peer's are outlined and read-only. "Add reaction" opens the emoji picker.
 *
 * Screen readers hear each chip's emoji as the platform names it; the Model carries no emoji names here.
 */
@Composable
internal fun ReactionsSheet(component: ReactionsComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed) {
        ReactionsBody(component)
    }
}

@Composable
private fun ReactionsBody(component: ReactionsComponent) {
    val model by component.model.subscribeAsState()
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = pluralStringResource(Res.plurals.chatsheet_reactions_title, model.count, model.count),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp).semantics { heading() },
        )
        SheetQuote(model.body, albumAsPhoto = true)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            model.rows.forEach { row -> ReactionRow(row, onRemove = component::onRemoveClicked) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            FilledTonalButton(
                onClick = component::onAddClicked,
                shapes = sheetButtonShapes(),
                modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                contentPadding =
                    ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight, hasStartIcon = true),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_add_reaction),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)),
                )
                Box(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MediumContainerHeight)))
                Text(
                    text = stringResource(Res.string.chatsheet_reactions_add),
                    style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight),
                )
            }
        }
    }
}

/** 72 dp min: 40 dp avatar, the name, then the chips wrapping with 8 dp gaps. A group: "You: 6 reactions". */
@Composable
private fun ReactionRow(row: ReactionsComponent.Row, onRemove: (String) -> Unit) {
    val you = stringResource(Res.string.chatsheet_reactions_you)
    val name = if (row.mine) you else row.name?.let { peerNameText(it) } ?: you
    val peer = row.name.takeUnless { row.mine }
    val spoken = peer?.let { peerNameSpoken(it) } ?: you
    val groupLabel = pluralStringResource(Res.plurals.chatsheet_reactions_row, row.emoji.size, spoken, row.emoji.size)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 72.dp)
                .semantics { contentDescription = groupLabel }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PeerAvatar(row.avatar, row.initial, row.colorIndex, AvatarSize.Medium)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(top = 8.dp).clearAndSetSemantics {}) {
                if (peer != null) PeerNameLine(peer, MaterialTheme.typography.bodyLarge)
                else Text(you, style = MaterialTheme.typography.bodyLarge)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.emoji.forEach { emoji ->
                    if (row.mine) {
                        MyChip(emoji = emoji, onClick = { onRemove(emoji) })
                    } else {
                        PeerChip(
                            emoji = emoji,
                            label = stringResource(Res.string.chatsheet_reactions_peer, name, emoji),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Your reaction: 32 dp secondary-container chip, small corners, the emoji and a 16 dp close icon; the touch target
 * reaches 48 dp. "Your reaction: 🙏", click label "Remove".
 */
@Composable
private fun MyChip(emoji: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AppTokens.Corner.small)
    val label = stringResource(Res.string.chatsheet_reactions_yours, emoji)
    val remove = stringResource(Res.string.chatsheet_reactions_remove)
    Box(
        modifier =
            Modifier.heightIn(min = AppTokens.Size.touchTarget)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    onClickLabel = remove,
                    role = Role.Button,
                    onClick = onClick,
                )
                .clearAndSetSemantics {
                    contentDescription = label
                    role = Role.Button
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = 32.dp)
                    .focusRing(focused, shape, colors.primary)
                    .clip(shape)
                    .background(colors.secondaryContainer)
                    .indication(interactions, ripple())
                    .padding(start = 10.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChipEmoji(emoji)
            Icon(
                painter = painterResource(Res.drawable.ic_close),
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(AppTokens.Size.iconSmall),
            )
        }
    }
}

/** The peer's reaction: an outlined read-only chip ("Sam K. reacted 🙏"). */
@Composable
private fun PeerChip(emoji: String, label: String) {
    val shape = RoundedCornerShape(AppTokens.Corner.small)
    Box(
        modifier =
            Modifier.heightIn(min = AppTokens.Size.touchTarget).clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.heightIn(min = 32.dp)
                    .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
                    .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            ChipEmoji(emoji)
        }
    }
}

/** The emoji at 18 dp: it stays the chip's size at any font scale. */
@Composable
private fun ChipEmoji(emoji: String) {
    val size = with(LocalDensity.current) { 18.dp.toSp() }
    Text(emoji, fontSize = size, maxLines = 1)
}

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun ReactionsPreviewFrame(dark: Boolean, component: ReactionsComponent) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 28.dp)) { ReactionsBody(component) }
        }
    }
}

@Preview
@Composable
private fun ReactionsLightPreview() = ReactionsPreviewFrame(dark = false, component = PreviewReactionsComponent())

@Preview
@Composable
private fun ReactionsDarkPreview() =
    ReactionsPreviewFrame(
        dark = true,
        component = PreviewReactionsComponent(mine = listOf("🙏", "🔥"), peer = listOf("🙏", "❤️")),
    )
