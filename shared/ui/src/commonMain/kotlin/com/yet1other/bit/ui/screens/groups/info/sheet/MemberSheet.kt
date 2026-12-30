package com.yet1other.bit.ui.screens.groups.info.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Item
import com.yet1other.bit.feature.groups.info.member.PreviewMemberSheetComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chatsheet_menu_view_profile
import com.yet1other.bit.resources.groups_cancel_invitation
import com.yet1other.bit.resources.groups_remove
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_person_remove
import com.yet1other.bit.resources.live_action_message_privately
import com.yet1other.bit.resources.profile_block
import com.yet1other.bit.resources.profile_unblock
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.groups.info.memberLine
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** A member (GroupInfo7 board): who they are, and what can be done, as rows of 56 dp. */
@Composable
internal fun MemberSheetBody(component: MemberSheetComponent) {
    val model by component.model.subscribeAsState()
    val member = model.member
    val title = peerNameSpoken(member.name)
    Column(
        Modifier.fillMaxWidth()
            .semantics { paneTitle = title }
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
    ) {
        MemberHead(member)
        model.items.forEach { item -> ItemRow(item, member.name) { component.onItemClicked(item) } }
    }
}

@Composable
private fun MemberHead(member: Member) {
    val line = memberLine(member)
    val label = "${peerNameSpoken(member.name, member.verified)}. $line"
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    heading()
                },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerAvatar(member.avatar, member.name.initial, 56.dp)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                PeerNameLine(member.name, MaterialTheme.typography.titleLarge, Modifier.weight(1f, fill = false))
                if (member.verified) VerifiedIcon()
            }
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ItemRow(item: Item, name: PeerName, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ends = item == Item.Remove || item == Item.CancelInvitation
    val text =
        when (item) {
            Item.MessagePrivately -> stringResource(Res.string.live_action_message_privately)
            Item.ViewProfile -> stringResource(Res.string.chatsheet_menu_view_profile)
            Item.Block -> stringResource(Res.string.profile_block, peerNameText(name))
            Item.Unblock -> stringResource(Res.string.profile_unblock, peerNameText(name))
            Item.Remove -> stringResource(Res.string.groups_remove)
            Item.CancelInvitation -> stringResource(Res.string.groups_cancel_invitation)
        }
    val icon =
        when (item) {
            Item.MessagePrivately -> Res.drawable.ic_chat
            Item.ViewProfile -> Res.drawable.ic_person
            Item.Block,
            Item.Unblock -> Res.drawable.ic_block
            Item.Remove,
            Item.CancelInvitation -> Res.drawable.ic_person_remove
        }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (ends) colors.error else colors.onSurface)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (ends) colors.error else colors.onSurface)
    }
}

@Preview
@Composable
private fun MemberSheetPreview() = GroupSheetPreview {
    MemberSheetBody(
        PreviewMemberSheetComponent(
            MemberSheetComponent.Model(
                PreviewGroupInfoComponent.MARIAM,
                listOf(Item.MessagePrivately, Item.ViewProfile, Item.Block, Item.Remove),
            ),
        ),
    )
}
