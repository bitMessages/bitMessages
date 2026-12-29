package com.yet1other.bit.ui.screens.groups.info

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Model
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Sheet
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent.State
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.groups_add
import com.yet1other.bit.resources.groups_add_title
import com.yet1other.bit.resources.groups_avatar_change_label
import com.yet1other.bit.resources.groups_avatar_changed
import com.yet1other.bit.resources.groups_back_to_chat
import com.yet1other.bit.resources.groups_change_not_possible
import com.yet1other.bit.resources.groups_changed
import com.yet1other.bit.resources.groups_creator
import com.yet1other.bit.resources.groups_creator_left_body
import com.yet1other.bit.resources.groups_creator_left_title
import com.yet1other.bit.resources.groups_edit_label
import com.yet1other.bit.resources.groups_encryption_body
import com.yet1other.bit.resources.groups_encryption_title
import com.yet1other.bit.resources.groups_full_body
import com.yet1other.bit.resources.groups_full_title
import com.yet1other.bit.resources.groups_in_reach
import com.yet1other.bit.resources.groups_invitation_cancelled
import com.yet1other.bit.resources.groups_invitation_sent
import com.yet1other.bit.resources.groups_invitations_sent
import com.yet1other.bit.resources.groups_leave_action
import com.yet1other.bit.resources.groups_member_invited
import com.yet1other.bit.resources.groups_members
import com.yet1other.bit.resources.groups_mute
import com.yet1other.bit.resources.groups_mute_label
import com.yet1other.bit.resources.groups_no_answer
import com.yet1other.bit.resources.groups_nobody_in_reach
import com.yet1other.bit.resources.groups_not_reached
import com.yet1other.bit.resources.groups_removed
import com.yet1other.bit.resources.groups_search_label
import com.yet1other.bit.resources.groups_search_tile
import com.yet1other.bit.resources.groups_section_in_area
import com.yet1other.bit.resources.groups_section_invited
import com.yet1other.bit.resources.groups_section_out_of_range
import com.yet1other.bit.resources.groups_unmute
import com.yet1other.bit.resources.groups_unmute_label
import com.yet1other.bit.resources.groups_you
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_logout
import com.yet1other.bit.resources.ic_notifications
import com.yet1other.bit.resources.ic_notifications_off
import com.yet1other.bit.resources.ic_person_add
import com.yet1other.bit.resources.ic_search
import com.yet1other.bit.resources.live_no_private_chat
import com.yet1other.bit.resources.profile_scroll_top
import com.yet1other.bit.resources.profile_trust_blocked
import com.yet1other.bit.ui.common.AppSheetSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameString
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.groups.GroupPersonLine
import com.yet1other.bit.ui.screens.groups.info.dialog.RemoveMemberDialog
import com.yet1other.bit.ui.screens.groups.info.sheet.EditGroupBody
import com.yet1other.bit.ui.screens.groups.info.sheet.MemberSheetBody
import com.yet1other.bit.ui.screens.groups.people.GroupPeopleContent
import com.yet1other.bit.ui.screens.groups.text
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The page of a group (GroupInfo7 board): the hero, Mute, Search and Add as tiles, what has to be known about the group, the open invitations and
 * the members by whether they are in this area. The rows are on cards. Back and, for the creator, the pencil float on top; the title pill fades in
 * once the hero has scrolled away.
 */
@Composable
internal fun GroupInfoContent(component: GroupInfoComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val motion = rememberAppMotion()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collectLatest { snackbars.showSnackbar(it.text()) }
    }

    Box(modifier.fillMaxSize().background(GroupedListDefaults.pageColor)) {
        val top = FloatingBarDefaults.topWindowInsets.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + ContentTop, bottom = bottom + 16.dp),
        ) {
            // Empty for the moment until the group is read.
            if (model.name.isNotEmpty()) page(model, component)
        }
        FloatingTopBar(
            navigationIcon = {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_arrow_back),
                    contentDescription = stringResource(Res.string.groups_back_to_chat),
                    onClick = component::onBackClicked,
                )
            },
            title = {
                AnimatedVisibility(visible = scrolled, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
                    TitlePill(model) {
                        scope.launch { if (motion.reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0) }
                    }
                }
            },
            actions = {
                if (model.yours) {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_edit),
                        contentDescription = stringResource(Res.string.groups_edit_label),
                        onClick = component::onEditClicked,
                    )
                }
            },
        )
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
    }
    AppSheetSlot(component.sheetSlot.subscribeAsState().value.child?.instance, { component.sheetSlot.value.child?.instance?.close() }) { sheet ->
        when (sheet) {
            is Sheet.Member -> MemberSheetBody(sheet.component)
            is Sheet.Edit -> EditGroupBody(sheet.component)
            is Sheet.Add -> GroupPeopleContent(sheet.component)
        }
    }
    when (val dialog = component.dialogSlot.subscribeAsState().value.child?.instance) {
        is Dialog.Remove -> RemoveMemberDialog(dialog.component)
        is Dialog.Block -> BlockPeerDialog(dialog.component)
        null -> Unit
    }
}

private fun Sheet.close() = when (this) {
    is Sheet.Member -> component.onDismissed()
    is Sheet.Edit -> component.onCloseClicked()
    is Sheet.Add -> component.onCloseClicked()
}

/** The bar is 56 dp (48 dp slots and 4 dp padding); the hero starts 8 dp under it, as on the profile. */
private val ContentTop = 64.dp

private suspend fun Notice.text(): String = when (this) {
    Notice.Changed -> getString(Res.string.groups_changed)
    Notice.AvatarChanged -> getString(Res.string.groups_avatar_changed)
    is Notice.Invited -> if (people.size == 1) {
        getString(Res.string.groups_invitation_sent, peerNameString(people.single()))
    } else {
        getPluralString(Res.plurals.groups_invitations_sent, people.size, people.size)
    }
    is Notice.Removed -> getString(Res.string.groups_removed, peerNameString(name))
    Notice.InvitationCancelled -> getString(Res.string.groups_invitation_cancelled)
    Notice.NotSaved -> getString(Res.string.common_not_saved)
    Notice.NotPossible -> getString(Res.string.groups_change_not_possible)
    Notice.NoPrivateChat -> getString(Res.string.live_no_private_chat)
}

private fun LazyListScope.page(model: Model, component: GroupInfoComponent) {
    item(key = "hero", contentType = "hero") { Hero(model, component::onAvatarClicked) }
    item(key = "tiles", contentType = "tiles") { Tiles(model, component) }
    model.creatorWhoLeft?.let { creator ->
        item(key = "creator left", contentType = "banner") {
            Banner(Res.drawable.ic_info, stringResource(Res.string.groups_creator_left_title), stringResource(Res.string.groups_creator_left_body, peerNameText(creator)))
        }
    }
    if (model.yours && model.full) {
        item(key = "full", contentType = "banner") {
            Banner(Res.drawable.ic_group, stringResource(Res.string.groups_full_title), stringResource(Res.string.groups_full_body, GroupLimits.MAX_MEMBERS))
        }
    }
    item(key = "encryption", contentType = "encryption") { Encryption() }
    section(Res.string.groups_section_invited, model.invited, component::onMemberClicked)

    item(key = "members", contentType = "section") { SectionTitle(pluralStringResource(Res.plurals.groups_members, model.members, model.members)) }
    val rows = if (model.canAdd) 2 else 1
    if (model.canAdd) item(key = "add", contentType = "add") { AddRow(GroupedListDefaults.shape(0, rows), component::onAddClicked) }
    model.you?.let { you ->
        item(key = "you", contentType = "member") { MemberRow(you, isYou = true, GroupedListDefaults.shape(rows - 1, rows), Modifier.gap(rows - 1)) }
    }
    section(Res.string.groups_section_in_area, model.inArea, component::onMemberClicked)
    section(Res.string.groups_section_out_of_range, model.outOfRange, component::onMemberClicked)
    item(key = "leave", contentType = "leave") { LeaveRow(component::onLeaveClicked) }
}

/** The rows of a card stand 2 dp apart. */
private fun Modifier.gap(index: Int) = if (index == 0) this else padding(top = GroupedListDefaults.Gap)

private fun LazyListScope.section(title: StringResource, people: List<Member>, onClick: (PeerId) -> Unit) {
    if (people.isEmpty()) return
    item(key = title.key, contentType = "section") { SectionTitle(stringResource(title, people.size)) }
    itemsIndexed(people, key = { _, it -> it.id.value }, contentType = { _, _ -> "member" }) { index, member ->
        MemberRow(member, isYou = false, GroupedListDefaults.shape(index, people.size), Modifier.animateItem().gap(index)) { onClick(member.id) }
    }
}

@Composable
private fun membersText(model: Model) = pluralStringResource(Res.plurals.groups_members, model.members, model.members)

/** "4 in this area"; nothing while you are alone. */
@Composable
private fun reachText(model: Model): String? = when {
    model.inArea.isNotEmpty() -> stringResource(Res.string.groups_in_reach, model.inArea.size)
    model.outOfRange.isNotEmpty() -> stringResource(Res.string.groups_nobody_in_reach)
    else -> null
}

@Composable
private fun Hero(model: Model, onAvatarClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val change = stringResource(Res.string.groups_avatar_change_label)
        val avatar = if (model.yours) Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onAvatarClick).semantics { contentDescription = change } else Modifier
        Box(Modifier.padding(bottom = 8.dp).then(avatar)) { GroupAvatar(model.name, model.avatar, AvatarSize.Hero) }
        Text(
            text = model.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        val words = listOfNotNull(membersText(model), reachText(model))
        Text(
            text = words.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { contentDescription = words.joinToString(", ") },
        )
    }
}

@Composable
private fun TitlePill(model: Model, onClick: () -> Unit) {
    val words = listOfNotNull(membersText(model), reachText(model))
    FloatingTitlePill(
        title = model.name,
        onClick = onClick,
        onClickLabel = stringResource(Res.string.profile_scroll_top),
        contentDescription = "${model.name}. ${words.joinToString(", ")}",
        avatar = { GroupAvatar(model.name, model.avatar, AvatarSize.Small) },
        titleIcons = if (model.muted) ({ FloatingTitlePillDefaults.TitleIcon(painterResource(Res.drawable.ic_notifications_off)) }) else null,
        status = { FloatingTitlePillDefaults.StatusText(words.joinToString(" · ")) },
    )
}

/** Side by side with one width; under each other at large text. */
@Composable
private fun Tiles(model: Model, component: GroupInfoComponent) {
    val tiles: @Composable (Modifier) -> Unit = { modifier ->
        Tile(
            icon = if (model.muted) Res.drawable.ic_notifications_off else Res.drawable.ic_notifications,
            text = stringResource(if (model.muted) Res.string.groups_unmute else Res.string.groups_mute),
            label = stringResource(if (model.muted) Res.string.groups_unmute_label else Res.string.groups_mute_label),
            onClick = component::onMuteClicked,
            modifier = modifier,
        )
        Tile(Res.drawable.ic_search, stringResource(Res.string.groups_search_tile), stringResource(Res.string.groups_search_label), component::onSearchClicked, modifier)
        if (model.canAdd) {
            Tile(Res.drawable.ic_person_add, stringResource(Res.string.groups_add), stringResource(Res.string.groups_add_title), component::onAddClicked, modifier)
        }
    }
    val space = Arrangement.spacedBy(8.dp)
    if (isLargeText) {
        Column(Modifier.fillMaxWidth(), space) { tiles(Modifier.fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), space) { tiles(Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
private fun Tile(icon: DrawableResource, text: String, label: String, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(GroupedListDefaults.OuterCorner))
            .background(GroupedListDefaults.rowColor)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .heightIn(min = 64.dp)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun Banner(icon: DrawableResource, title: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .padding(top = GroupedListDefaults.GroupSpacing)
            .fillMaxWidth()
            .background(colors.tertiaryContainer, RoundedCornerShape(GroupedListDefaults.OuterCorner))
            .padding(16.dp)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = colors.onTertiaryContainer)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onTertiaryContainer)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onTertiaryContainer)
        }
    }
}

@Composable
private fun Encryption() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .padding(top = GroupedListDefaults.GroupSpacing)
            .fillMaxWidth()
            .background(GroupedListDefaults.rowColor, GroupedListDefaults.shape(0, 1))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(painterResource(Res.drawable.ic_lock), contentDescription = null, tint = color, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
        Column {
            Text(stringResource(Res.string.groups_encryption_title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(Res.string.groups_encryption_body), style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun AddRow(shape: Shape, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    CardRow(shape, onClick = onClick) {
        Box(Modifier.size(AvatarSize.Medium).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_person_add), contentDescription = null, tint = colors.onSecondaryContainer)
        }
        Text(stringResource(Res.string.groups_add_title), style = MaterialTheme.typography.bodyLarge, color = colors.primary)
    }
}

@Composable
private fun LeaveRow(onClick: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    CardRow(GroupedListDefaults.shape(0, 1), Modifier.padding(top = GroupedListDefaults.GroupSpacing), minHeight = 56.dp, onClick) {
        Icon(painterResource(Res.drawable.ic_logout), contentDescription = null, tint = error, modifier = Modifier.padding(horizontal = 8.dp))
        Text(stringResource(Res.string.groups_leave_action), style = MaterialTheme.typography.bodyLarge, color = error)
    }
}

/** [onClick] null: the row opens nothing. */
@Composable
private fun CardRow(shape: Shape, modifier: Modifier = Modifier, minHeight: Dp = 64.dp, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(GroupedListDefaults.rowColor)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = minHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Under a member's name: "Blocked", "No answer yet", "Nearby", "Seen 13:05". */
@Composable
internal fun memberLine(member: Member): String {
    val state = member.state
    return when {
        member.blocked -> stringResource(Res.string.profile_trust_blocked)
        state is Member.State.Joined -> state.reach.text()
        else -> stringResource(
            when ((state as Member.State.Invited).arrived) {
                true -> Res.string.groups_no_answer
                false -> Res.string.groups_not_reached
                null -> Res.string.groups_member_invited
            },
        )
    }
}

/** With the tag Creator. Your own row says "You" and opens nothing. */
@Composable
private fun MemberRow(member: Member, isYou: Boolean, shape: Shape, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val line = if (isYou) stringResource(Res.string.groups_you) else memberLine(member)
    val creator = stringResource(Res.string.groups_creator)
    CardRow(shape, modifier, onClick = onClick) {
        GroupPersonLine(
            name = member.name,
            avatar = member.avatar,
            verified = member.verified,
            line = line,
            spoken = if (member.creator) "$line, $creator" else line,
            reach = member.near && !isYou,
            modifier = Modifier.weight(1f),
        )
        if (member.creator) {
            Text(creator, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

@Preview
@Composable
private fun GroupCreatorPreview() = InfoPreview(State.Creator)

@Preview
@Composable
private fun GroupCreatorDarkPreview() = InfoPreview(State.Creator, dark = true)

@Preview
@Composable
private fun GroupMemberPreview() = InfoPreview(State.Member)

@Preview
@Composable
private fun GroupMemberDarkPreview() = InfoPreview(State.Member, dark = true)

@Preview
@Composable
private fun GroupInvitedPreview() = InfoPreview(State.Invited)

@Preview
@Composable
private fun GroupCreatorLeftPreview() = InfoPreview(State.CreatorLeft)

@Preview
@Composable
private fun GroupFullPreview() = InfoPreview(State.Full)

@Preview
@Composable
private fun GroupNobodyNearPreview() = InfoPreview(State.NobodyNear)

@Preview
@Composable
private fun GroupAlonePreview() = InfoPreview(State.Alone)

@Preview(fontScale = 2f)
@Composable
private fun GroupLargeTextPreview() = InfoPreview(State.Invited)

@Composable
private fun InfoPreview(state: State, dark: Boolean = false) {
    AppTheme(darkTheme = dark) { GroupInfoContent(PreviewGroupInfoComponent(state)) }
}
