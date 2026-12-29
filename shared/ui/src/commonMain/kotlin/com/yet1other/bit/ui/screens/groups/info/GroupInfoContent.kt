package com.yet1other.bit.ui.screens.groups.info

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Model
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.groups.GroupPersonLine
import com.yet1other.bit.ui.screens.groups.InviteContent
import com.yet1other.bit.ui.screens.groups.info.dialog.RemoveMemberDialog
import com.yet1other.bit.ui.screens.groups.info.dialog.RenameGroupDialog
import com.yet1other.bit.ui.screens.groups.info.menu.MemberMenu
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The page of a group (ADR-061), as the profile of a person: the hero (avatar, name, "8 members · 4 in reach"), Add members, Mute and Leave,
 * and everybody in it. Back and, for the creator, Rename float on top; the title pill fades in once the hero has scrolled away.
 */
@Composable
internal fun GroupInfoContent(component: GroupInfoComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val menu = component.menuSlot.subscribeAsState().value.child?.instance
    val motion = rememberAppMotion()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collectLatest { snackbars.showSnackbar(getString(it.text)) }
    }

    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { it.onCloseClicked() },
        page = { InviteContent(it) },
        modifier = modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val top = FloatingBarDefaults.topWindowInsets.asPaddingValues().calculateTopPadding()
            val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentPadding = PaddingValues(top = top + ContentTop, bottom = bottom + AppTokens.Spacing.space200),
            ) {
                // Empty for the moment until the group is read.
                if (model.name.isNotEmpty()) {
                    item(key = "hero", contentType = "hero") { Hero(model) }
                    item(key = "actions", contentType = "actions") { Actions(model, component) }
                    item(key = "title", contentType = "title") { MembersTitle() }
                }
                items(model.people, key = { it.id.value }, contentType = { "member" }) { member ->
                    Box {
                        MemberRow(member, onClick = { component.onMemberClicked(member.id) })
                        if (menu?.member == member.id) MemberMenu(menu.component)
                    }
                }
            }
            FloatingTopBar(
                navigationIcon = {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_arrow_back),
                        contentDescription = stringResource(Res.string.common_back),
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
                            contentDescription = stringResource(Res.string.groups_rename),
                            onClick = component::onRenameClicked,
                        )
                    }
                },
            )
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
        }
    }
    when (val dialog = component.dialogSlot.subscribeAsState().value.child?.instance) {
        is Dialog.Rename -> RenameGroupDialog(dialog.component)
        is Dialog.Remove -> RemoveMemberDialog(dialog.component)
        is Dialog.Block -> BlockPeerDialog(dialog.component)
        null -> Unit
    }
}

/** The bar is 56 dp (48 dp slots and 4 dp padding); the hero starts 8 dp under it, as on the profile. */
private val ContentTop = 64.dp

private val Notice.text
    get() = when (this) {
        Notice.NotSaved -> Res.string.common_not_saved
        Notice.NotPossible -> Res.string.groups_change_not_possible
        Notice.NoPrivateChat -> Res.string.live_no_private_chat
    }

@Composable
private fun membersText(model: Model) = pluralStringResource(Res.plurals.groups_members, model.members, model.members)

@Composable
private fun reachText(model: Model) = stringResource(Res.string.groups_in_reach, model.reachable)

@Composable
private fun Hero(model: Model) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AppTokens.Spacing.space300, end = AppTokens.Spacing.space300, top = 8.dp, bottom = AppTokens.Spacing.space200),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
    ) {
        GroupAvatar(model.name, model.colorIndex, AvatarSize.Hero)
        Text(
            text = model.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        val spoken = "${membersText(model)}, ${reachText(model)}"
        Text(
            text = "${membersText(model)} · ${reachText(model)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { contentDescription = spoken },
        )
    }
}

@Composable
private fun TitlePill(model: Model, onClick: () -> Unit) {
    FloatingTitlePill(
        title = model.name,
        onClick = onClick,
        onClickLabel = stringResource(Res.string.profile_scroll_top),
        contentDescription = "${model.name}. ${membersText(model)}, ${reachText(model)}",
        avatar = { GroupAvatar(model.name, model.colorIndex, AvatarSize.Small) },
        titleIcons = if (model.muted) ({ FloatingTitlePillDefaults.TitleIcon(painterResource(Res.drawable.ic_notifications_off)) }) else null,
        status = { FloatingTitlePillDefaults.StatusText("${membersText(model)} · ${reachText(model)}") },
    )
}

/** Centred, wrapping when the width runs out, full width at large text, as on the profile. */
@Composable
private fun Actions(model: Model, component: GroupInfoComponent) {
    val button = if (isLargeText) Modifier.fillMaxWidth() else Modifier
    val reduce = rememberAppMotion().reduceMotion
    val height = ButtonDefaults.MinHeight
    val padding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true)
    val shapes = ButtonDefaults.shapes().let { if (reduce) ButtonShapes(it.shape, it.shape) else it }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppTokens.Spacing.space300),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
        ) {
            if (model.yours) {
                Button(component::onAddClicked, shapes, button, enabled = !model.full, contentPadding = padding) {
                    ButtonContent(Res.drawable.ic_person_add, stringResource(Res.string.groups_add_title))
                }
            }
            FilledTonalToggleButton(
                checked = model.muted,
                onCheckedChange = { component.onMuteClicked() },
                modifier = button,
                shapes = ToggleButtonDefaults.shapesFor(height).let { if (reduce) ToggleButtonShapes(it.shape, it.shape, it.checkedShape) else it },
                contentPadding = padding,
            ) { ButtonContent(Res.drawable.ic_notifications_off, stringResource(Res.string.groups_mute)) }
            FilledTonalButton(component::onLeaveClicked, shapes, button, contentPadding = padding) {
                ButtonContent(Res.drawable.ic_logout, stringResource(Res.string.groups_leave_confirm))
            }
        }
        if (model.yours && model.full) {
            Text(
                text = stringResource(Res.string.groups_full, model.members),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ButtonContent(icon: DrawableResource, label: String) {
    val height = ButtonDefaults.MinHeight
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
    Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
    Text(label, textAlign = TextAlign.Center)
}

@Composable
private fun MembersTitle() {
    Text(
        text = stringResource(Res.string.groups_members_title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AppTokens.Spacing.space200, end = AppTokens.Spacing.space200, top = AppTokens.Spacing.space300, bottom = AppTokens.Spacing.space100)
            .semantics { heading() },
    )
}

/** "You · Creator", "Invited", "Blocked", "In the area". Your own row opens nothing. */
@Composable
private fun MemberRow(member: Member, onClick: () -> Unit) {
    val words = listOfNotNull(
        if (member.you) stringResource(Res.string.groups_you) else null,
        if (member.creator) stringResource(Res.string.groups_creator) else null,
        if (member.blocked) stringResource(Res.string.profile_trust_blocked) else null,
        when {
            !member.joined -> stringResource(Res.string.groups_member_invited)
            member.you || member.blocked -> null
            else -> stringResource(if (member.reachable) Res.string.reach_nearby else Res.string.reach_not_nearby)
        },
    )
    GroupPersonLine(
        name = member.name,
        avatar = member.avatar,
        verified = member.verified,
        line = words.joinToString(" · "),
        spoken = words.joinToString(", "),
        reach = member.reachable,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (member.you) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
    )
}

@Preview
@Composable
private fun YourGroupLightPreview() {
    AppTheme(darkTheme = false) { GroupInfoContent(PreviewGroupInfoComponent()) }
}

@Preview
@Composable
private fun GroupDarkPreview() {
    AppTheme(darkTheme = true) { GroupInfoContent(PreviewGroupInfoComponent(yours = false)) }
}
