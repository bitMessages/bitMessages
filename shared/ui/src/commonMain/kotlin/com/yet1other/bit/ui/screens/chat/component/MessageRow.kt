package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.absoluteOffset
import com.yet1other.bit.resources.saved_forwarded_from
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.Note
import com.yet1other.bit.feature.chat.ChatComponent.Quote
import com.yet1other.bit.feature.chat.ChatComponent.Reactions
import com.yet1other.bit.feature.chat.ChatComponent.Author
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.peerNameSpoken
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import com.yet1other.bit.ui.common.ReactionChipItem
import com.yet1other.bit.ui.common.ReactionChipRow
import com.yet1other.bit.ui.common.ReactionOverflowChip
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Swipe distance that replies (Motion specimens: 56 dp), and how far the row follows the finger. */
private val SwipeThreshold = 56.dp
private val SwipeMax = 72.dp

/** Between an author's avatar and the bubbles. */
private val AvatarGap = 8.dp

/**
 * One message in the list: the quote it answers, the bubble, reaction chips overlapping the bubble's lower
 * edge, the note ("Queued in the Outbox") and "Send again". Aligned to its side with 16 dp page margins; a
 * selected message gets a full-width primary 12 % band. Swipe toward the end replies when [canReply]
 * (threshold 56 dp, a tick, then the row springs back). As in Telegram for Android, a tap anywhere on the bubble
 * opens the message menu ([onClick] gets the bubble's coordinates and the touch point in them, so the menu can sit
 * next to the bubble, or at the touch on a long one; no point for a keyboard or screen-reader click) and a long
 * press selects the message (a tick). While selecting, both toggle the message.
 *
 * A message of one to three big emoji is different, as in Telegram: a tap on an emoji plays its animation once
 * ([EmojiPlayback]; nothing happens when it has none), so a long press opens the menu, which has Select. A tap on the
 * time still opens the menu. Screen readers keep "Message actions" as the click, and get Select and one action per
 * emoji that can be played.
 *
 * Where several people write, their name and code stand above the first bubble of a run ([Item.Message.author]); a tap on
 * them opens the author's menu ([onAuthorClick], [authorMenu]). Their avatar stands beside the last bubble of the run
 * ([endsRun]) and opens the same menu; screen readers have the name for that. Without selection ([canSelect]) a long press opens the
 * message menu, as a tap does.
 *
 * Screen readers get the bubble as one element ("Sam: Are you still at the camp? 14:02.") with "Message
 * actions" as the click action, Select as the long-press action and Reply as a custom action; the quote, chips
 * and Send again are their own buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageRow(
    message: Item.Message,
    peerName: String,
    canReply: Boolean,
    selecting: Boolean,
    onClick: (LayoutCoordinates?, Offset?) -> Unit,
    onLongPress: () -> Unit,
    onReply: () -> Unit,
    onQuoteClick: () -> Unit,
    onReactionClick: (String) -> Unit,
    onMoreReactionsClick: () -> Unit,
    onSendAgainClick: () -> Unit,
    modifier: Modifier = Modifier,
    searchQuery: String? = null,
    canSelect: Boolean = true,
    /** No bubble of the same run follows. */
    endsRun: Boolean = true,
    onAuthorClick: () -> Unit = {},
    authorMenu: (@Composable () -> Unit)? = null,
    /** A long press on a link in the text; [linkMenu] opens at the touch. */
    onLinkLongPress: (MessageLink) -> Unit = {},
    linkMenu: (@Composable () -> Unit)? = null,
    /** The play circle of a voice message. */
    onVoiceClick: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipe = remember { Animatable(0f) }
    val coordinates = remember { CoordinatesHolder() }
    val currentOnReply by rememberUpdatedState(onReply)
    val swipeEnabled = canReply && !selecting

    val label = messageLabel(message, message.author?.let { peerNameSpoken(it.name, it.verified) } ?: peerName)
    val actionsLabel = stringResource(Res.string.chat_message_actions)
    val selectLabel = stringResource(Res.string.chat_action_select)
    val replyLabel = stringResource(Res.string.chat_action_reply)
    val voice = message.body as? Body.Voice
    val voiceLabel = voice?.let { stringResource(if (it.playing) Res.string.chat_voice_pause else Res.string.chat_voice_play) }
    // Screen readers can't reach the links inside the bubble's text, so each one has its actions on the bubble.
    val uriHandler = LocalUriHandler.current
    val links = rememberMessageLinks(message.body)
    val linkLabels = links?.found.orEmpty().map { stringResource(Res.string.chat_action_open_link, it.text) }
    val linkMenuLabels = links?.found.orEmpty().map { stringResource(Res.string.chat_action_link_menu, it.text) }
    val activeLinks by rememberUpdatedState(links.takeUnless { selecting })
    val currentOnLinkLongPress by rememberUpdatedState(onLinkLongPress)
    val playback = rememberEmojiPlayback((message.body as? Body.Text)?.bigEmoji.orEmpty())
    // A tap on big emoji plays them, and a chat without selection has nothing else for a long press: both open the menu.
    val longPressOpensMenu = playback != null || !canSelect
    val playable = playback?.playableOnce().orEmpty()
    val playLabels = playable.map { stringResource(Res.string.chat_emoji_play, emojiName(playback!!.emoji[it])) }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val highlight = rememberHighlightAlpha(message.highlighted)
    val shape = BubbleDefaults.shape(message.mine, message.joined)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (message.selected) Modifier.background(colors.primary.copy(alpha = 0.12f)) else Modifier)
            .then(
                if (swipeEnabled) {
                    Modifier.pointerInput(rtl) {
                        val threshold = SwipeThreshold.toPx()
                        val max = SwipeMax.toPx()
                        var offset = 0f
                        var crossed = false
                        detectHorizontalDragGestures(
                            onDragStart = {
                                offset = swipe.value
                                crossed = false
                            },
                            onDragEnd = {
                                if (crossed) currentOnReply()
                                scope.launch { swipe.animateTo(0f, motion.fastSpatial()) }
                            },
                            onDragCancel = { scope.launch { swipe.animateTo(0f, motion.fastSpatial()) } },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                offset = (offset + if (rtl) -amount else amount).coerceIn(0f, max)
                                val target = offset
                                scope.launch { swipe.snapTo(target) }
                                if (!crossed && target >= threshold) {
                                    crossed = true
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                } else if (crossed && target < threshold) {
                                    crossed = false
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        // The reply icon waits 32 dp before the start edge and comes in with the row (state read in layout/draw).
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((swipe.value - 32.dp.toPx()).roundToInt(), 0) }
                .graphicsLayer { alpha = (swipe.value / SwipeThreshold.toPx()).coerceIn(0f, 1f) }
                .size(32.dp)
                .clip(CircleShape)
                .background(colors.secondaryContainer)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(Res.drawable.ic_reply),
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(swipe.value.roundToInt(), 0) }
                .padding(horizontal = 16.dp)
                .padding(start = if (message.author != null) AvatarSize.Small + AvatarGap else 0.dp),
            horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            message.author?.takeUnless { message.joined }?.let { author ->
                Box {
                    AuthorLine(author, onAuthorClick)
                    authorMenu?.invoke()
                }
            }
            message.quote?.let { QuoteBlock(it, peerName, onQuoteClick) }
            Box {
                MessageBubble(
                    body = message.body,
                    mine = message.mine,
                    time = message.time,
                    status = message.status,
                    joined = message.joined,
                    searchQuery = searchQuery,
                    links = links.takeUnless { selecting },
                    header = message.forwardedFrom?.let { stringResource(Res.string.saved_forwarded_from, it) },
                    playback = playback,
                    onVoiceClick = onVoiceClick,
                    modifier = Modifier
                        // onPlaced, not onGloballyPositioned: the menu only needs the node, and global position callbacks
                        // would run for every visible bubble on every scroll frame.
                        .onPlaced { coordinates.value = it }
                        // Notes where a touch lands, in the same coordinates, without taking it from the click below. A
                        // touch that turns into a scroll is forgotten, so a later keyboard or screen-reader click has none.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
                                coordinates.tap = down
                                val link = activeLinks?.at(coordinates.value, down)
                                if (link == null) {
                                    if (waitForUpOrCancellation(PointerEventPass.Initial) == null) coordinates.tap = null
                                    return@awaitEachGesture
                                }
                                // The link takes the touch from the bubble and has no long press of its own, so the bubble
                                // times it here and then takes the rest of the touch: the lift does not open the link.
                                var ended = false
                                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    waitForUpOrCancellation(PointerEventPass.Initial)
                                    ended = true
                                }
                                coordinates.tap = null
                                if (ended) return@awaitEachGesture
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                coordinates.link = down
                                currentOnLinkLongPress(link)
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .focusRing(focused, shape, colors.primary)
                        .focusRing(highlight > 0f, shape, colors.primary.copy(alpha = highlight), width = 2.dp)
                        .clip(shape)
                        .combinedClickable(
                            interactionSource = interactions,
                            indication = if (playback != null && !selecting) null else ripple(),
                            onClickLabel = if (selecting) null else actionsLabel,
                            onLongClickLabel = if (selecting) null else if (longPressOpensMenu) actionsLabel else selectLabel,
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (longPressOpensMenu && !selecting) onClick(coordinates.value, coordinates.tap) else onLongPress()
                                coordinates.tap = null
                            },
                            onClick = {
                                val tap = coordinates.tap
                                coordinates.tap = null
                                val onMessage = selecting || playback == null || tap == null ||
                                    playback.onTap(playback.indexAt(coordinates.value, tap))
                                if (onMessage) onClick(coordinates.value, tap)
                            },
                        )
                        .semantics {
                            contentDescription = label
                            if (selecting) selected = message.selected
                            val actions = buildList {
                                if (swipeEnabled) add(CustomAccessibilityAction(replyLabel) { onReply(); true })
                                if (!selecting) {
                                    voiceLabel?.let { add(CustomAccessibilityAction(it) { onVoiceClick(); true }) }
                                    if (playback != null) {
                                        if (canSelect) add(CustomAccessibilityAction(selectLabel) { onLongPress(); true })
                                        playable.forEachIndexed { i, emoji ->
                                            add(CustomAccessibilityAction(playLabels[i]) { playback.play(emoji); true })
                                        }
                                    }
                                    links?.found.orEmpty().forEachIndexed { i, link ->
                                        add(CustomAccessibilityAction(linkLabels[i]) { uriHandler.open(link.url); true })
                                        add(CustomAccessibilityAction(linkMenuLabels[i]) { currentOnLinkLongPress(link); true })
                                    }
                                }
                            }
                            if (actions.isNotEmpty()) customActions = actions
                        },
                )
                linkMenu?.let { menu ->
                    Box(Modifier.absoluteOffset { IntOffset(coordinates.link.x.roundToInt(), coordinates.link.y.roundToInt()) }) { menu() }
                }
            }
            message.reactions?.let { reactions ->
                MessageReactions(
                    reactions = reactions,
                    peerName = peerName,
                    onReactionClick = onReactionClick,
                    onMoreClick = onMoreReactionsClick,
                    modifier = Modifier.overlapAbove(12.dp),
                )
            }
            message.note?.let { NoteLine(it, message.body, peerName) }
            if (message.sendAgain) {
                SendAgainButton(message.body, shown = !selecting, onClick = onSendAgainClick)
            }
        }
        message.author?.takeIf { endsRun }?.let { author ->
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(swipe.value.roundToInt(), 0) }
                    .padding(start = 16.dp),
            ) {
                PeerAvatar(
                    author.avatar,
                    author.initial,
                    AvatarSize.Small,
                    Modifier.clearAndSetSemantics { }.clip(CircleShape).clickable(onClick = onAuthorClick),
                )
                // The name is above another bubble: the menu opens here.
                if (message.joined) authorMenu?.invoke()
            }
        }
    }
}

/** Lays the content out [amount] higher than its place, taking that much less height (CSS negative margin). */
private fun Modifier.overlapAbove(amount: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = amount.roundToPx()
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) {
        placeable.place(0, -shift)
    }
}

/** The tapped quote's original: a 2 dp primary outline for 1 s that fades (instant on and off under reduce motion). */
@Composable
private fun rememberHighlightAlpha(highlighted: Boolean): Float {
    val motion = rememberAppMotion()
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(highlighted) {
        if (!highlighted) {
            alpha.snapTo(0f)
            return@LaunchedEffect
        }
        alpha.snapTo(1f)
        delay(HIGHLIGHT_MILLIS)
        if (motion.reduceMotion) alpha.snapTo(0f) else alpha.animateTo(0f, tween(300, easing = LinearEasing))
    }
    return alpha.value
}

private const val HIGHLIGHT_MILLIS = 1_000L

private class CoordinatesHolder {
    var value: LayoutCoordinates? = null

    /** The last touch on the bubble, until a click uses it. */
    var tap: Offset? = null

    /** The last long press on a link. */
    var link: Offset = Offset.Zero
}

/** "You: Yes, at the east side. 14:03. Read 14:04." with the status, note and reactions in words. */
@Composable
private fun messageLabel(message: Item.Message, peerName: String): String {
    val sender = if (message.mine) stringResource(Res.string.chat_you) else peerName
    val content = bodyLabel(message.body, message.mine, peerName)
    val main = if (message.body is Body.Album) content else stringResource(Res.string.chat_bubble_label, sender, content)
    val note = message.note
    val status = message.status?.takeIf { note !is Note.Read && note !is Note.Queued }?.let { statusText(it) }
    val noteText = note?.let { noteText(it, message.body, peerName) }
    val reactions = message.reactions?.let { reactions ->
        val names = reactions.chips.map { emojiName(it.emoji) }
        val more = if (reactions.more > 0) pluralStringResource(Res.plurals.common_reactions_more, reactions.more, reactions.more) else null
        stringResource(Res.string.chat_reactions_label, (names + listOfNotNull(more)).joinToString(", "))
    }
    val selected = if (message.selected) stringResource(Res.string.chat_selected_state) else null
    val forwarded = message.forwardedFrom?.let { stringResource(Res.string.saved_forwarded_from, it) }
    return spokenLine(selected, forwarded, main, message.time, status, noteText, reactions)
}

/** What a body says to a screen reader: the text, "File trail-map.pdf, 840 KB, Fast transfer", the album line. */
@Composable
internal fun bodyLabel(body: Body, mine: Boolean, peerName: String): String = when (body) {
    is Body.Text -> body.text
    is Body.File -> {
        val size = body.transport?.let { stringResource(Res.string.chat_meta_join, bytesText(body.bytes), transportText(it)) }
            ?: bytesText(body.bytes)
        stringResource(if (body.photo) Res.string.chat_photo_label else Res.string.chat_file_label, body.name, size)
    }
    is Body.Album -> {
        val size = bytesText(body.bytes)
        if (mine) {
            pluralStringResource(Res.plurals.chat_album_sent, body.count, body.count, size)
        } else {
            spokenLine(
                pluralStringResource(Res.plurals.chat_album_from, body.count, body.count, peerName, size),
                stringResource(Res.string.chat_album_downloaded, body.downloaded),
            )
        }
    }
    is Body.Voice -> spokenLine(
        stringResource(Res.string.chat_voice_label, body.duration),
        body.arrival?.let { voiceArrivalText(it) }
            ?: if (!mine && !body.played) stringResource(Res.string.chat_voice_unplayed) else null,
    )
    Body.NeedsUpdate -> stringResource(Res.string.chat_body_needs_update)
}

@Composable
private fun noteText(note: Note, body: Body, peerName: String): String = when (note) {
    is Note.Read -> stringResource(Res.string.chat_note_read, note.time)
    is Note.Queued -> note.failsInHours?.let { stringResource(Res.string.chat_note_queued_fails, it) }
        ?: stringResource(Res.string.chat_note_queued)
    Note.WaitsForNearby -> stringResource(
        when {
            body is Body.File && body.photo -> Res.string.chat_note_waits_photo
            body is Body.File -> Res.string.chat_note_waits_file
            body is Body.Album && body.count == 1 -> Res.string.chat_note_waits_photo
            body is Body.Album -> Res.string.chat_note_waits_photos
            else -> Res.string.chat_note_waits_message
        },
        peerName,
    )
    Note.Failed -> stringResource(Res.string.chat_note_failed)
    Note.TooOldToSendAgain -> stringResource(Res.string.chat_note_too_old)
    Note.NotSent -> stringResource(Res.string.live_not_sent)
    Note.Paused -> stringResource(Res.string.chat_note_paused, peerName)
}

/** The small line under a bubble; Failed in the error colour. Part of the bubble's label, so hidden here. */
@Composable
private fun NoteLine(note: Note, body: Body, peerName: String) {
    val error = note is Note.Failed || note is Note.TooOldToSendAgain || note is Note.NotSent
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.padding(horizontal = 4.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (error) {
            Icon(painterResource(Res.drawable.ic_error), contentDescription = null, tint = color, modifier = Modifier.size(ButtonDefaults.SmallIconSize))
        }
        Text(noteText(note, body, peerName), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/**
 * A small text button "Send again" (send icon) with a 48 dp touch area. Not [shown] while messages are selected: it keeps
 * its place then, so the list does not move, and a tap goes to the row.
 */
@Composable
private fun SendAgainButton(body: Body, shown: Boolean, onClick: () -> Unit) {
    val label = stringResource(Res.string.chat_send_again_label, bodySummary(body))
    TextButton(
        onClick = onClick,
        enabled = shown,
        contentPadding = ButtonDefaults.SmallContentPadding,
        modifier = Modifier
            .padding(start = 4.dp)
            .then(if (shown) Modifier.semantics { contentDescription = label } else Modifier.alpha(0f).clearAndSetSemantics { }),
    ) {
        Icon(painterResource(Res.drawable.ic_send), contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(Res.string.chat_send_again), modifier = Modifier.clearAndSetSemantics { })
    }
}

/**
 * Who wrote the messages under it, where several people write: a 48 dp high button with the name, its code and the
 * verified icon. The avatar is beside the last bubble. Read as "Alex, fingerprint starts B71C" with "Open options".
 */
@Composable
private fun AuthorLine(author: Author, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AppTokens.Corner.small)
    val description = peerNameSpoken(author.name, author.verified)
    val options = stringResource(Res.string.live_nickname_options)
    Row(
        modifier = Modifier
            // The name lines up with the bubble; the 4 dp around it are touch area.
            .offset(x = (-4).dp)
            .heightIn(min = AppTokens.Size.touchTarget)
            .focusRing(focused, shape, colors.primary)
            .clip(shape)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = options) {
                    onClick()
                    true
                }
            }
            .clickable(interactionSource = interactions, indication = ripple(), onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerNameLine(author.name, MaterialTheme.typography.titleSmall, Modifier.weight(1f, fill = false), color = colors.onSurface)
        if (author.verified) {
            Icon(
                painterResource(Res.drawable.ic_verified_filled),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
    }
}

/** Who wrote the quoted message, as said: the author of a forwarded copy, you, the author where several write, or the peer. */
@Composable
internal fun Quote.who(peerName: String): String =
    from ?: if (mine) stringResource(Res.string.chat_you) else author?.let { peerNameSpoken(it) } ?: peerName

/** [Quote.who] as drawn: a person is the name with its code, after their avatar where several people write. */
@Composable
internal fun QuoteWho(quote: Quote, peerName: String, color: Color) {
    val style = MaterialTheme.typography.titleSmall
    val author = quote.author.takeIf { quote.from == null && !quote.mine }
    if (author != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            quote.avatar?.let { PeerAvatar(it, author.initial, QuoteAvatarSize) }
            PeerNameLine(author, style, Modifier.weight(1f, fill = false), color = color)
        }
    } else {
        Text(quote.who(peerName), style = style, color = color, maxLines = 1)
    }
}

/** As high as the line of the name. */
private val QuoteAvatarSize = 20.dp

/**
 * The quote above a reply: reply icon, who and one line of the original on surface-container-highest,
 * 48 dp minimum height. A tap shows the original ([onClick]); the list scrolls to it.
 */
@Composable
internal fun QuoteBlock(quote: Quote, peerName: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!quote.isHere) return MissingQuote(modifier)
    val colors = MaterialTheme.colorScheme
    val who = quote.who(peerName)
    val text = bodySummary(quote.body)
    val label = stringResource(Res.string.chat_quote_label, who, text)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AppTokens.Corner.medium)
    Row(
        modifier = modifier
            .widthIn(max = BubbleDefaults.MaxWidth)
            .heightIn(min = AppTokens.Size.touchTarget)
            .focusRing(focused, shape, colors.primary)
            .clip(shape)
            .background(colors.surfaceContainerHighest)
            .clickable(
                interactionSource = interactions,
                indication = ripple(),
                onClickLabel = stringResource(Res.string.chat_show_original),
                role = Role.Button,
                onClick = onClick,
            )
            .clearAndSetSemantics {
                contentDescription = label
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(Res.drawable.ic_reply),
            contentDescription = null,
            tint = colors.onSurface,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
        Column(Modifier.weight(1f, fill = false)) {
            QuoteWho(quote, peerName, colors.onSurface)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** In place of a quote whose original is not on this phone; there is nothing to go to. */
@Composable
private fun MissingQuote(modifier: Modifier) {
    Text(
        stringResource(Res.string.chat_quote_missing),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .widthIn(max = BubbleDefaults.MaxWidth)
            .clip(RoundedCornerShape(AppTokens.Corner.medium))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/**
 * Reaction chips under a bubble: up to 5, else 4 and "+N" ([Reactions.more], opens who reacted). Each chip
 * is a button labelled as the design says ("Sam reacted thumbs up. Double tap to add the same").
 */
@Composable
internal fun MessageReactions(
    reactions: Reactions,
    peerName: String,
    onReactionClick: (String) -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = reactions.chips.map { chip ->
        val name = emojiName(chip.emoji)
        val description = when {
            chip.mine && chip.count > 1 -> stringResource(Res.string.chat_reaction_both, peerName, name)
            chip.mine && chip.pending -> stringResource(Res.string.chat_reaction_mine_pending, name)
            chip.mine -> stringResource(Res.string.chat_reaction_mine, name)
            else -> stringResource(Res.string.chat_reaction_peer, peerName, name)
        }
        ReactionChipItem(
            key = chip.emoji,
            emoji = chip.emoji,
            count = chip.count,
            selected = chip.mine,
            contentDescription = description,
            pending = chip.pending,
        )
    }
    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReactionChipRow(
            items = items,
            onChipClick = { onReactionClick(it.emoji) },
            onOverflowClick = onMoreClick,
            maxChips = Int.MAX_VALUE,
        )
        if (reactions.more > 0) ReactionOverflowChip(reactions.more, onClick = onMoreClick)
    }
}
