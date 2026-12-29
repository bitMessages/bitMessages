package com.yet1other.bit.ui.screens.groups.info.menu

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent.Item
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chatsheet_menu_view_profile
import com.yet1other.bit.resources.groups_remove
import com.yet1other.bit.resources.groups_take_back
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_person_remove
import com.yet1other.bit.resources.live_action_message_privately
import com.yet1other.bit.resources.profile_block
import com.yet1other.bit.resources.profile_unblock
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The menu of a member, at their row (put it in the row's Box): as the author's menu of a chat, and Remove for the creator. */
@Composable
internal fun MemberMenu(component: MemberMenuComponent) {
    val model by component.model.subscribeAsState()
    val colors = MaterialTheme.colorScheme
    val title = peerNameSpoken(model.name)
    val name = peerNameText(model.name)
    DropdownMenu(
        expanded = true,
        onDismissRequest = component::onDismissed,
        modifier = Modifier.widthIn(min = 232.dp).semantics { paneTitle = title },
        offset = DpOffset(x = AppTokens.Spacing.space800, y = 0.dp),
        shape = RoundedCornerShape(AppTokens.Corner.extraSmall),
        containerColor = colors.surfaceContainerHigh,
        shadowElevation = AppTokens.Elevation.level2,
    ) {
        model.items.forEach { item ->
            val [icon, text] = when (item) {
                Item.ViewProfile -> Res.drawable.ic_person to stringResource(Res.string.chatsheet_menu_view_profile)
                Item.MessagePrivately -> Res.drawable.ic_lock to stringResource(Res.string.live_action_message_privately)
                Item.Remove -> Res.drawable.ic_person_remove to stringResource(Res.string.groups_remove)
                Item.TakeBack -> Res.drawable.ic_person_remove to stringResource(Res.string.groups_take_back)
                Item.Block -> Res.drawable.ic_block to stringResource(Res.string.profile_block, name)
                Item.Unblock -> Res.drawable.ic_block to stringResource(Res.string.profile_unblock, name)
            }
            DropdownMenuItem(
                text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
                onClick = { component.onItemClicked(item) },
                leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.icon)) },
                colors = MenuDefaults.itemColors(textColor = colors.onSurface, leadingIconColor = colors.onSurfaceVariant),
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
        }
    }
}
