package com.yet1other.bit.ui.screens.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.live.LiveComponent
import com.yet1other.bit.feature.live.LiveComponent.Dialog
import com.yet1other.bit.feature.live.LiveComponent.Menu
import com.yet1other.bit.feature.live.LiveComponent.Message
import com.yet1other.bit.feature.live.LiveComponent.Model
import com.yet1other.bit.feature.live.PreviewLiveComponent
import com.yet1other.bit.feature.live.menu.nickname.NicknameMenuComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.live_empty_body
import com.yet1other.bit.resources.live_empty_title
import com.yet1other.bit.resources.live_scroll_latest
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.groupchat.component.ScrollToLatestButton
import com.yet1other.bit.ui.screens.live.component.LiveBanner
import com.yet1other.bit.ui.screens.live.component.LiveComposer
import com.yet1other.bit.ui.screens.live.component.LiveMessageItem
import com.yet1other.bit.ui.screens.live.component.LiveTopBar
import com.yet1other.bit.ui.screens.live.dialog.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.live.menu.message.LiveMessageMenu
import com.yet1other.bit.ui.screens.live.menu.nickname.NicknameMenu
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * C5 Live area (Live.dc.html, Live-states): the floating top bar, the public banner, the feed of peers' messages
 * (nickname button above each bubble), your own ("Sent") and system lines, and the floating composer. A tapped
 * nickname opens its menu at that message; a long press opens the message menu over the screen; Block asks first.
 * [showBack]: false when the Live area is shown next to the chat list, which stays reachable.
 */
@Composable
fun LiveContent(component: LiveComponent, modifier: Modifier = Modifier, showBack: Boolean = true) {
    val model by component.model.subscribeAsState()
    val menuSlot by component.menuSlot.subscribeAsState()
    val dialogSlot by component.dialogSlot.subscribeAsState()
    val menu = menuSlot.child?.instance
    val nicknameMenu = (menu as? Menu.Nickname)?.component
    val messageMenu = (menu as? Menu.MessageActions)?.component
    // The message whose nickname was tapped: the menu opens there (UI state, like the scroll position).
    var tappedNickname by remember { mutableStateOf<MessageKey?>(null) }
    val anchor = nicknameMenu?.let { nicknameAnchor(it, tappedNickname, model.messages) }

    Box(modifier.fillMaxSize()) {
        LiveChat(
            model = model,
            showBack = showBack,
            component = component,
            onNicknameClicked = { key ->
                tappedNickname = key
                component.onNicknameClicked(key)
            },
            menuAnchor = anchor,
            nicknameMenu = nicknameMenu,
            covered = messageMenu != null,
        )
        if (messageMenu != null) LiveMessageMenu(messageMenu, Modifier.fillMaxSize())
    }

    dialogSlot.child?.instance?.let { dialog ->
        when (dialog) {
            is Dialog.Block -> BlockPeerDialog(dialog.component)
        }
    }
}

/** The tapped message when it is the menu's peer's, else that peer's latest message (a menu opened by the app). */
@Composable
private fun nicknameAnchor(menu: NicknameMenuComponent, tapped: MessageKey?, messages: List<Message>): MessageKey? {
    val peer = menu.model.subscribeAsState().value.peer
    fun Message.byPeer() = this is Message.Incoming && author.peer == peer
    return tapped?.takeIf { key -> messages.any { it.key == key && it.byPeer() } }
        ?: messages.lastOrNull { it.byPeer() }?.key
}

@Composable
private fun LiveChat(
    model: Model,
    showBack: Boolean,
    component: LiveComponent,
    onNicknameClicked: (MessageKey) -> Unit,
    menuAnchor: MessageKey?,
    nicknameMenu: NicknameMenuComponent?,
    covered: Boolean,
) {
    val motion = rememberAppMotion()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var topHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    val topPadding = with(density) { topHeight.toDp() }
    val bottomPadding = with(density) { bottomHeight.toDp() }
    val left = model.inArea == 0
    // Newest at the bottom: the list runs from the composer up.
    val reversed = remember(model.messages) { model.messages.asReversed() }
    val awayFromLatest by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    suspend fun scrollToLatest() {
        if (motion.reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
    }

    // A new message at the bottom: follow it when the list was at the latest one, or when it is yours.
    val newest = reversed.firstOrNull()
    LaunchedEffect(newest?.key) {
        if (newest == null) return@LaunchedEffect
        if (listState.firstVisibleItemIndex <= 1 || newest is Message.Outgoing) scrollToLatest()
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            // The message menu covers the feed; screen readers skip what is under it.
            .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (model.messages.isEmpty()) {
                EmptyState(
                    title = stringResource(Res.string.live_empty_title),
                    icon = painterResource(Res.drawable.ic_public),
                    body = if (left) null else pluralStringResource(Res.plurals.live_empty_body, model.inArea, model.inArea),
                    iconShape = null,
                    modifier = Modifier.fillMaxSize().padding(top = topPadding, bottom = bottomPadding),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        // The list starts 16 dp below the banner.
                        top = topPadding + 16.dp,
                        bottom = bottomPadding + 8.dp,
                    ),
                ) {
                    items(reversed, key = { it.key.value }) { message ->
                        LiveMessageItem(
                            message = message,
                            onNicknameClicked = onNicknameClicked,
                            onLongPressed = component::onMessageLongPressed,
                            onSwipedToReply = component::onSwipedToReply,
                            nicknameMenu = if (nicknameMenu != null && message.key == menuAnchor) {
                                { NicknameMenu(nicknameMenu) }
                            } else {
                                null
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = motion.defaultEffects(),
                                placementSpec = if (motion.reduceMotion) null else motion.defaultSpatial(),
                                fadeOutSpec = motion.fastEffects(),
                            ),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topHeight = it.height },
            ) {
                LiveTopBar(inArea = model.inArea, showBack = showBack, onBackClicked = component::onBackClicked)
                LiveBanner(left = left, modifier = Modifier.padding(horizontal = 16.dp))
            }

            ScrollToLatestButton(
                visible = awayFromLatest && model.messages.isNotEmpty(),
                label = stringResource(Res.string.live_scroll_latest),
                onClick = { scope.launch { scrollToLatest() } },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = bottomPadding),
            )

            LiveComposer(
                composer = model.composer,
                left = left,
                onTextChanged = component::onTextChanged,
                onSendClicked = component::onSendClicked,
                onReplyCancelled = component::onReplyCancelled,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { bottomHeight = it.height },
            )
        }
    }
}

@Composable
private fun LivePreview(state: PreviewLiveComponent.State, dark: Boolean) {
    AppTheme(darkTheme = dark) {
        LiveContent(remember(state) { PreviewLiveComponent(state) })
    }
}

@Preview
@Composable
private fun LiveLightPreview() = LivePreview(PreviewLiveComponent.State.Normal, dark = false)

@Preview
@Composable
private fun LiveDarkPreview() = LivePreview(PreviewLiveComponent.State.Normal, dark = true)

@Preview
@Composable
private fun LiveNicknameMenuPreview() = LivePreview(PreviewLiveComponent.State.Menu, dark = false)

@Preview
@Composable
private fun LiveMessageMenuPreview() = LivePreview(PreviewLiveComponent.State.MessageMenu, dark = false)

@Preview
@Composable
private fun LiveMessageMenuDarkPreview() = LivePreview(PreviewLiveComponent.State.MessageMenu, dark = true)

@Preview
@Composable
private fun LiveEmptyPreview() = LivePreview(PreviewLiveComponent.State.Empty, dark = false)

@Preview
@Composable
private fun LiveLeftPreview() = LivePreview(PreviewLiveComponent.State.Left, dark = false)

@Preview
@Composable
private fun LiveLeftDarkPreview() = LivePreview(PreviewLiveComponent.State.Left, dark = true)

@Preview
@Composable
private fun LiveLimitNearPreview() = LivePreview(PreviewLiveComponent.State.LimitNear, dark = false)

@Preview
@Composable
private fun LiveLimitOverPreview() = LivePreview(PreviewLiveComponent.State.LimitOver, dark = false)

@Preview
@Composable
private fun LiveLimitOverDarkPreview() = LivePreview(PreviewLiveComponent.State.LimitOver, dark = true)

@Preview
@Composable
private fun LiveNotSentPreview() = LivePreview(PreviewLiveComponent.State.NotSent, dark = false)

@Preview
@Composable
private fun LiveBlockPreview() = LivePreview(PreviewLiveComponent.State.Block, dark = false)
