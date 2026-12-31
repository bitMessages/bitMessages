package com.yet1other.bit.ui.screens.profile.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent.Overlay
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent.State
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent.BlockRow
import com.yet1other.bit.feature.profile.main.ProfileComponent.Dialog
import com.yet1other.bit.feature.profile.main.ProfileComponent.Menu
import com.yet1other.bit.feature.profile.main.ProfileComponent.Model
import com.yet1other.bit.feature.profile.main.ProfileComponent.Page
import com.yet1other.bit.feature.profile.main.ProfileComponent.Reach
import com.yet1other.bit.feature.profile.main.ProfileComponent.SeenTime
import com.yet1other.bit.feature.profile.main.ProfileComponent.Tile
import com.yet1other.bit.feature.profile.main.ProfileComponent.Verification
import com.yet1other.bit.feature.profile.page.verify.PreviewVerifyComponent
import com.yet1other.bit.feature.profile.page.verify.VerifyComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.DetailsDangerRow
import com.yet1other.bit.ui.common.DetailsHero
import com.yet1other.bit.ui.common.DetailsNote
import com.yet1other.bit.ui.common.DetailsPage
import com.yet1other.bit.ui.common.DetailsTile
import com.yet1other.bit.ui.common.DetailsTiles
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.NotSavedEffect
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.profile.dialog.UnverifyDialog
import com.yet1other.bit.ui.screens.profile.menu.more.ProfileMenu
import com.yet1other.bit.ui.screens.profile.page.verify.VerifyContent
import com.yet1other.bit.ui.screens.tab.main.dateText
import com.yet1other.bit.ui.screens.tab.main.weekdayText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C7 peer profile with the parts of the group page: the hero (avatar, name with the verified badge, reach), the tiles,
 * whether they are verified, how the chat is encrypted, and Block or Unblock. The menu, the dialogs and the
 * verification page ([AppPageSlot], over the profile) come from the component's slots.
 */
@Composable
fun ProfileContent(component: ProfileComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val dialogSlot by component.dialogSlot.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    NotSavedEffect(component.notSaved, snackbars)

    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { page ->
            when (page) {
                is Page.Verify -> page.component.onCloseClicked()
            }
        },
        page = { page ->
            when (page) {
                is Page.Verify -> VerifyContent(page.component)
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        DetailsPage(
            backLabel = stringResource(Res.string.common_back),
            onBack = component::onBackClicked,
            snackbars = snackbars,
            titlePill = { onClick -> TitlePill(model, onClick) },
            actions = { if (model.hasMenu) MoreButton(component) },
        ) {
            if (model.read) page(model, component)
        }
    }
    when (val dialog = dialogSlot.child?.instance) {
        is Dialog.Block -> BlockPeerDialog(dialog.component)
        is Dialog.Unverify -> UnverifyDialog(dialog.component)
        null -> Unit
    }
}

@Composable
private fun MoreButton(component: ProfileComponent) {
    val menuSlot by component.menuSlot.subscribeAsState()
    Box {
        CircleIconButton(
            painter = painterResource(Res.drawable.ic_more_vert),
            contentDescription = stringResource(Res.string.common_more_options),
            onClick = component::onMoreClicked,
        )
        when (val menu = menuSlot.child?.instance) {
            is Menu.More -> ProfileMenu(menu.component)
            null -> Unit
        }
    }
}

private fun LazyListScope.page(model: Model, component: ProfileComponent) {
    item(key = "hero", contentType = "hero") { Hero(model) }
    if (model.tiles.isNotEmpty())
        item(key = "tiles", contentType = "tiles") { Tiles(model.tiles, component::onTileClicked) }
    model.verification?.let { verification ->
        item(key = "verification", contentType = "note") {
            VerificationNote(verification, peerNameText(model.peer.name), component::onVerifyClicked)
        }
    }
    item(key = "encryption", contentType = "note") {
        DetailsNote(
            Res.drawable.ic_lock,
            stringResource(Res.string.chat_encrypted),
            stringResource(Res.string.profile_encryption_body),
        )
    }
    model.block?.let { block ->
        item(key = "block", contentType = "block") {
            val text = if (block == BlockRow.Block) Res.string.profile_block else Res.string.profile_unblock
            DetailsDangerRow(
                Res.drawable.ic_block,
                stringResource(text, peerNameText(model.peer.name)),
                component::onBlockClicked,
            )
        }
    }
}

/** Paler while they are blocked. */
@Composable
private fun Avatar(model: Model, size: Dp) =
    PeerAvatar(
        avatar = model.peer.avatar,
        initial = model.peer.initial,
        colorIndex = model.peer.colorIndex,
        size = size,
        modifier = Modifier.alpha(if (model.reach == Reach.Blocked) AppTokens.Opacity.disabledContent else 1f),
    )

/** The nickname wraps here and is never cut. */
@Composable
private fun Hero(model: Model) {
    val verified = model.verification == Verification.Verified
    val spoken = peerNameSpoken(model.peer.name, verified)
    DetailsHero(avatar = { Avatar(model, AvatarSize.Hero) }, words = reachWords(model.reach)) {
        Row(
            modifier =
                Modifier.clearAndSetSemantics {
                    contentDescription = spoken
                    heading()
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PeerNameLine(
                name = model.peer.name,
                style = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
                modifier = Modifier.weight(1f, fill = false),
                maxLines = Int.MAX_VALUE,
            )
            if (verified) VerifiedIcon(Modifier.size(AppTokens.Size.icon))
        }
    }
}

/** One node: "Sam K., verified, fingerprint starts 7C41. Nearby". */
@Composable
private fun TitlePill(model: Model, onClick: () -> Unit) {
    val verified = model.verification == Verification.Verified
    val muted = Tile.Unmute in model.tiles
    val words = reachWords(model.reach)
    FloatingTitlePill(
        title = peerNameText(model.peer.name),
        titleContent = { style -> PeerNameLine(model.peer.name, style, Modifier.weight(1f, fill = false)) },
        onClick = onClick,
        onClickLabel = stringResource(Res.string.profile_scroll_top),
        contentDescription = "${peerNameSpoken(model.peer.name, verified)}. ${words.joinToString(", ")}",
        avatar = { Avatar(model, AvatarSize.Small) },
        titleIcons =
            if (verified || muted) {
                {
                    if (verified) FloatingTitlePillDefaults.TitleIcon(painterResource(Res.drawable.ic_verified))
                    if (muted) FloatingTitlePillDefaults.TitleIcon(painterResource(Res.drawable.ic_notifications_off))
                }
            } else {
                null
            },
        status = { FloatingTitlePillDefaults.StatusText(words.joinToString(" · ")) },
    )
}

@Composable
private fun Tiles(tiles: List<Tile>, onClick: (Tile) -> Unit) = DetailsTiles {
    tiles.forEach { tile ->
        val message = stringResource(Res.string.profile_action_message)
        val [icon, text, label] =
            when (tile) {
                Tile.Message -> Triple(Res.drawable.ic_chat, message, message)
                Tile.Mute ->
                    Triple(
                        Res.drawable.ic_notifications,
                        stringResource(Res.string.groups_mute),
                        stringResource(Res.string.profile_mute_label),
                    )
                Tile.Unmute ->
                    Triple(
                        Res.drawable.ic_notifications_off,
                        stringResource(Res.string.groups_unmute),
                        stringResource(Res.string.profile_unmute_label),
                    )
                Tile.Search ->
                    Triple(
                        Res.drawable.ic_search,
                        stringResource(Res.string.groups_search_tile),
                        stringResource(Res.string.groups_search_label),
                    )
            }
        DetailsTile(icon, text, label, { onClick(tile) })
    }
}

/** Taking a verification back is in the menu. */
@Composable
private fun VerificationNote(verification: Verification, name: String, onVerify: () -> Unit) =
    when (verification) {
        Verification.NotVerified ->
            DetailsNote(
                Res.drawable.ic_qr_code_scanner,
                stringResource(Res.string.profile_action_verify),
                stringResource(Res.string.profile_verify_why, name),
                onVerify,
            )
        Verification.Verified ->
            DetailsNote(
                Res.drawable.ic_verified,
                stringResource(Res.string.profile_trust_verified),
                stringResource(Res.string.profile_verified_body, name),
            )
    }

/** "Nearby", "Blocked", or "Out of range" and "Seen 13:05". */
@Composable
private fun reachWords(reach: Reach): List<String> =
    when (reach) {
        Reach.Nearby -> listOf(stringResource(Res.string.reach_nearby))
        Reach.Blocked -> listOf(stringResource(Res.string.profile_trust_blocked))
        is Reach.OutOfRange ->
            listOfNotNull(
                stringResource(Res.string.reach_not_nearby),
                reach.lastSeen?.let { stringResource(Res.string.people_seen, it.text()) },
            )
    }

@Composable
private fun SeenTime.text(): String =
    when (this) {
        is SeenTime.Today -> clock
        is SeenTime.ThisWeek -> weekdayText(day)
        is SeenTime.Earlier -> dateText(date)
    }

@Composable
private fun ProfilePreview(
    state: State,
    dark: Boolean = false,
    overlay: Overlay? = null,
    verify: VerifyComponent.Step? = null,
) {
    AppTheme(darkTheme = dark) { ProfileContent(PreviewProfileComponent(state, overlay, verify)) }
}

@Preview @Composable private fun ProfileNotVerifiedPreview() = ProfilePreview(State.NotVerified)

@Preview @Composable private fun ProfileNotVerifiedDarkPreview() = ProfilePreview(State.NotVerified, dark = true)

@Preview @Composable private fun ProfileVerifiedPreview() = ProfilePreview(State.Verified)

@Preview @Composable private fun ProfileVerifiedDarkPreview() = ProfilePreview(State.Verified, dark = true)

@Preview @Composable private fun ProfileOutOfRangePreview() = ProfilePreview(State.OutOfRange)

@Preview @Composable private fun ProfileMutedPreview() = ProfilePreview(State.Muted)

@Preview @Composable private fun ProfileBlockedPreview() = ProfilePreview(State.Blocked)

@Preview @Composable private fun ProfileBlockedDarkPreview() = ProfilePreview(State.Blocked, dark = true)

@Preview @Composable private fun ProfileUnreadPreview() = ProfilePreview(State.Unread)

@Preview @Composable private fun ProfileMenuOpenPreview() = ProfilePreview(State.Verified, overlay = Overlay.Menu)

@Preview
@Composable
private fun ProfileBlockConfirmDarkPreview() =
    ProfilePreview(State.NotVerified, dark = true, overlay = Overlay.BlockConfirm)

@Preview
@Composable
private fun ProfileVerifyPagePreview() = ProfilePreview(State.NotVerified, verify = PreviewVerifyComponent.COMPARE)

@Preview(fontScale = 2f) @Composable private fun ProfileLargeTextPreview() = ProfilePreview(State.OutOfRange)
