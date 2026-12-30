package com.yet1other.bit.ui.screens.chat.sheet.forward

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.Target
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent.TargetReach
import com.yet1other.bit.feature.chat.sheet.forward.PreviewForwardComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AppSearchBar
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.SavedAvatar
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.screens.chat.sheet.SheetQuote
import com.yet1other.bit.ui.screens.chat.sheet.sheetButtonShapes
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Forward to (Chat.dc.html "forward", "forward-photo"): "Forward to", what is forwarded (chat_bubble with the quote, or
 * image "Photo · 800 KB"), the search field, then people and groups with a checkbox each (the line under the name says
 * who gets it), and "Send to 1 chat". Targets that cannot get it are at 38 % and not checkable.
 */
@Composable
internal fun ForwardSheet(component: ForwardComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed) {
        ForwardBody(component)
    }
}

@Composable
private fun ForwardBody(component: ForwardComponent) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.chatsheet_forward_title)
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp).semantics { heading() },
        )
        if (model.count > 1) {
            Text(
                text = pluralStringResource(Res.plurals.forward_count, model.count, model.count),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
        SheetQuote(model.body, contentPadding = PaddingValues(horizontal = 24.dp))
        AppSearchBar(
            query = model.query,
            onQueryChange = component::onQueryChanged,
            placeholder = stringResource(Res.string.chatsheet_forward_search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        )
        if (model.targets.isEmpty()) {
            Text(
                text = stringResource(Res.string.chatsheet_forward_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier.padding(horizontal = 24.dp, vertical = 16.dp).semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
            )
        } else {
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(model.targets, key = { it.chat.value }) { target ->
                    TargetRow(target, onClick = { component.onTargetClicked(target.chat) })
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = component::onSendClicked,
                shapes = sheetButtonShapes(),
                enabled = model.canSend,
                modifier = Modifier.heightIn(min = height).semantics { liveRegion = LiveRegionMode.Polite },
                contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_send),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
                )
                Box(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                Text(
                    text =
                        if (model.checked > 0) {
                            pluralStringResource(Res.plurals.chatsheet_forward_send, model.checked, model.checked)
                        } else {
                            stringResource(Res.string.chatsheet_attach_send)
                        },
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
        }
    }
}

/**
 * 64 dp min: 40 dp avatar, the name and the reach line with its 20 dp icon, a checkbox. The whole row toggles; one node
 * for screen readers ("Levan. Out of range. Photos go only to people nearby. Not available").
 */
@Composable
private fun TargetRow(target: Target, onClick: () -> Unit) {
    val reach = reachText(target.reach)
    val saved = target.kind == ForwardComponent.TargetKind.Saved
    val name = if (saved) stringResource(Res.string.saved_title) else target.name
    val notAvailable = stringResource(Res.string.chatsheet_forward_not_available)
    val peer = target.peer
    val spoken = if (peer?.nickname != null) peerNameSpoken(peer) else name
    val label = listOfNotNull(spoken, reach, notAvailable.takeUnless { target.available }).joinToString(". ")
    val contentAlpha = if (target.available) 1f else AppTokens.Opacity.disabledContent
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(
                    value = target.checked,
                    enabled = target.available,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .clearAndSetSemantics { contentDescription = label }
                .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (saved) {
            SavedAvatar(size = AvatarSize.Medium, modifier = Modifier.alpha(contentAlpha))
        } else {
            PeerAvatar(
                avatar = target.avatar,
                initial = target.initials,
                colorIndex = target.colorIndex,
                size = AvatarSize.Medium,
                modifier = Modifier.alpha(contentAlpha),
            )
        }
        Column(Modifier.weight(1f).alpha(contentAlpha)) {
            if (peer != null) {
                PeerNameLine(peer, MaterialTheme.typography.bodyLarge, codeAlone = true)
            } else {
                Text(name, style = MaterialTheme.typography.bodyLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(reachIcon(target.reach)),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(AppTokens.Size.iconMedium),
                )
                Text(
                    reach,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Checkbox(checked = target.checked, onCheckedChange = null, enabled = target.available)
    }
}

@Composable
private fun reachText(reach: TargetReach): String =
    when (reach) {
        TargetReach.OnThisPhone -> stringResource(Res.string.saved_only_here)
        TargetReach.Nearby -> stringResource(Res.string.chatsheet_forward_nearby)
        TargetReach.WaitsInOutbox -> stringResource(Res.string.chatsheet_forward_waits)
        TargetReach.PhotosOnlyNearby -> stringResource(Res.string.chatsheet_forward_photos_nearby)
        is TargetReach.Members -> pluralStringResource(Res.plurals.chatsheet_forward_members, reach.count, reach.count)
        is TargetReach.MembersInRange ->
            pluralStringResource(Res.plurals.chatsheet_forward_members_in_range, reach.count, reach.count)
    }

private fun reachIcon(reach: TargetReach): DrawableResource =
    when (reach) {
        TargetReach.OnThisPhone -> Res.drawable.ic_smartphone
        TargetReach.Nearby -> Res.drawable.ic_radar
        TargetReach.WaitsInOutbox,
        TargetReach.PhotosOnlyNearby -> Res.drawable.ic_link_off
        is TargetReach.Members,
        is TargetReach.MembersInRange -> Res.drawable.ic_group
    }

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun ForwardPreviewFrame(dark: Boolean, photo: Boolean) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 28.dp)) { ForwardBody(PreviewForwardComponent(photo = photo)) }
        }
    }
}

@Preview @Composable private fun ForwardLightPreview() = ForwardPreviewFrame(dark = false, photo = false)

@Preview @Composable private fun ForwardDarkPhotoPreview() = ForwardPreviewFrame(dark = true, photo = true)
