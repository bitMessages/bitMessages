package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.FileTap
import com.yet1other.bit.feature.chat.main.ChatComponent.Transfer
import com.yet1other.bit.feature.chat.main.ChatComponent.Transport
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.messageTextStyle
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.photo.PhotoGrid
import com.yet1other.bit.ui.screens.chat.photo.PhotoTiles
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Sizes and colours of chat bubbles (Chat.dc.html `.ch-bub`). */
internal object BubbleDefaults {
    /** Text and file bubbles. */
    val MaxWidth: Dp = 288.dp

    /** Albums and the file transfer bar. */
    val MediaWidth: Dp = 264.dp

    /** Voice messages. */
    val VoiceWidth: Dp = 268.dp

    /** Outgoing: primary-container. Incoming: surface-container-high. */
    @Composable
    fun containerColor(mine: Boolean): Color =
        if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh

    @Composable
    fun contentColor(mine: Boolean): Color =
        if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface

    /**
     * 16 dp corners with a 4 dp tail at the bottom on the sender's side; a bubble that joins the one above ([joined])
     * also gets a 4 dp corner at the top on that side.
     */
    fun shape(mine: Boolean, joined: Boolean): Shape {
        val big = AppTokens.Corner.large
        val small = AppTokens.Corner.extraSmall
        return if (mine) {
            RoundedCornerShape(
                topStart = big,
                topEnd = if (joined) small else big,
                bottomEnd = small,
                bottomStart = big,
            )
        } else {
            RoundedCornerShape(
                topStart = if (joined) small else big,
                topEnd = big,
                bottomEnd = big,
                bottomStart = small,
            )
        }
    }
}

/**
 * One chat bubble as the list and the message menu draw it: [body] with the time and, for own messages, the [status]
 * icon. Draws only; the caller adds clicks, the screen reader label and the selection. Photos fill the bubble shape
 * edge to edge ([PhotoBubble]). Hidden from screen readers: the caller labels it. [searchQuery]: while searching the
 * chat, its occurrences in a text are marked. Web addresses in a text open on tap (their tap wins over the caller's
 * bubble tap) where the caller passes [links].
 */
@Composable
internal fun MessageBubble(
    body: Body,
    mine: Boolean,
    time: String,
    status: MessageStatus?,
    modifier: Modifier = Modifier,
    joined: Boolean = false,
    searchQuery: String? = null,
    links: MessageLinks? = null,
    /** "Forwarded from Sam" in Saved messages, above the text. */
    header: String? = null,
    /** Plays the emoji of a big-emoji message; without it they stay still. */
    playback: EmojiPlayback? = null,
    /** The play circle of a voice message; null draws it without a click (the message menu). */
    onVoiceClick: (() -> Unit)? = null,
    /** "edited" before the time. */
    edited: Boolean = false,
    /** Learns where the photos are. */
    tiles: PhotoTiles? = null,
    /** How far a file is ([fileStateText]). */
    fileWords: String? = null,
    /** On the name and the size of a file. */
    fileModifier: Modifier = Modifier,
) {
    val shape = BubbleDefaults.shape(mine, joined)
    when {
        body is Body.Photos ->
            PhotoBubble(body, mine, time, status, shape, modifier, searchQuery, links, header, edited, tiles)
        body is Body.Text && body.bigEmoji.isNotEmpty() && header == null ->
            BigEmoji(body, mine, time, status, modifier, playback, edited)
        else ->
            Column(
                modifier =
                    modifier
                        .widthIn(max = if (body is Body.Voice) BubbleDefaults.VoiceWidth else BubbleDefaults.MaxWidth)
                        .clip(shape)
                        .background(BubbleDefaults.containerColor(mine))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides BubbleDefaults.contentColor(mine)) {
                    if (header != null) BubbleHeader(header)
                    when (body) {
                        is Body.Text -> {
                            BubbleText(body.text, searchQuery, links)
                            BubbleTimeRow(time, status, Modifier.align(Alignment.End), edited = edited)
                        }
                        is Body.File -> {
                            FileBody(body, mine, fileWords, fileModifier)
                            if (body.caption.isNotEmpty()) BubbleText(body.caption, searchQuery, links)
                            BubbleTimeRow(time, status, Modifier.align(Alignment.End))
                        }
                        is Body.Voice -> VoiceBody(body, mine, time, status, onVoiceClick)
                        Body.NeedsUpdate -> {
                            Text(
                                stringResource(Res.string.chat_body_needs_update),
                                style = messageTextStyle(),
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                            BubbleTimeRow(time, status, Modifier.align(Alignment.End))
                        }
                        is Body.Photos -> Unit
                    }
                }
            }
    }
}

/** The text of a message, or a photo's caption: what is searched for is marked, links open on a tap. */
@Composable
private fun BubbleText(text: String, searchQuery: String?, links: MessageLinks?, modifier: Modifier = Modifier) {
    val match =
        SpanStyle(
            background = MaterialTheme.colorScheme.tertiaryContainer,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    val linkStyles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
    val shown =
        remember(text, searchQuery, match, links) {
            searchHighlighted(text, searchQuery, match).withLinks(links?.found.orEmpty(), linkStyles)
        }
    Text(
        shown,
        style = messageTextStyle(),
        onTextLayout = { links?.layout = it },
        modifier = modifier.onPlaced { links?.place = it }.clearAndSetSemantics {},
    )
}

/**
 * Photos with the time on a pill over them; a caption stands under them in the bubble's colour, with the time as in any
 * bubble. [header]: "Forwarded from Sam", above them.
 */
@Composable
private fun PhotoBubble(
    body: Body.Photos,
    mine: Boolean,
    time: String,
    status: MessageStatus?,
    shape: Shape,
    modifier: Modifier,
    searchQuery: String?,
    links: MessageLinks?,
    header: String?,
    edited: Boolean,
    tiles: PhotoTiles?,
) {
    CompositionLocalProvider(LocalContentColor provides BubbleDefaults.contentColor(mine)) {
        Column(modifier.width(BubbleDefaults.MediaWidth).clip(shape).background(BubbleDefaults.containerColor(mine))) {
            if (header != null)
                BubbleHeader(header, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp))
            Box {
                PhotoGrid(body, tiles = tiles)
                if (body.caption.isEmpty())
                    TimePill(time, status, Modifier.align(Alignment.BottomEnd).padding(6.dp), edited)
            }
            if (body.caption.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    BubbleText(body.caption, searchQuery, links)
                    BubbleTimeRow(time, status, Modifier.align(Alignment.End), edited = edited)
                }
            }
        }
    }
}

@Composable
private fun BubbleHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clearAndSetSemantics {},
    )
}

/** Time and status on a dark pill over a photo ([OverPhotoColors]). */
@Composable
internal fun TimePill(time: String, status: MessageStatus?, modifier: Modifier = Modifier, edited: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = OverPhotoColors.container,
        contentColor = OverPhotoColors.content,
    ) {
        BubbleTimeRow(
            time = time,
            status = status,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            iconSize = AppTokens.Size.iconSmall,
            readTint = OverPhotoColors.read(MaterialTheme.colorScheme),
            failedTint = OverPhotoColors.failed(MaterialTheme.colorScheme),
            edited = edited,
        )
    }
}

/** "14:03" and the status icon, end-aligned under the content; "edited 14:03" once the text was changed. */
@Composable
internal fun BubbleTimeRow(
    time: String,
    status: MessageStatus?,
    modifier: Modifier = Modifier,
    iconSize: Dp = AppTokens.Size.iconMedium,
    readTint: Color = MaterialTheme.colorScheme.primary,
    failedTint: Color = MaterialTheme.colorScheme.error,
    edited: Boolean = false,
) {
    Row(
        modifier = modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (edited)
            Text(stringResource(Res.string.chat_edited), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Text(time, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        if (status != null) MessageStatusIcon(status, size = iconSize, readTint = readTint, failedTint = failedTint)
    }
}

/**
 * The status icon map (13-ui-coverage): Queued outbox, Sending schedule, Sent check, Delivered done_all, Read done_all
 * in primary, Failed error in the error colour. A change cross-fades (instant under reduce motion). Decorative: the
 * bubble label says the status.
 */
@Composable
internal fun MessageStatusIcon(
    status: MessageStatus,
    modifier: Modifier = Modifier,
    size: Dp = AppTokens.Size.iconMedium,
    readTint: Color = MaterialTheme.colorScheme.primary,
    failedTint: Color = MaterialTheme.colorScheme.error,
) {
    val motion = rememberAppMotion()
    val base = LocalContentColor.current
    Crossfade(
        targetState = status,
        modifier = modifier.size(size),
        animationSpec = motion.stateChange(),
        label = "status",
    ) { shown ->
        val tint =
            when (shown) {
                MessageStatus.Read -> readTint
                MessageStatus.Failed -> failedTint
                else -> base
            }
        Icon(painterResource(statusIcon(shown)), contentDescription = null, modifier = Modifier.size(size), tint = tint)
    }
}

private fun statusIcon(status: MessageStatus): DrawableResource =
    when (status) {
        MessageStatus.Queued -> Res.drawable.ic_status_queued
        MessageStatus.Sending -> Res.drawable.ic_status_sending
        MessageStatus.Sent -> Res.drawable.ic_status_sent
        MessageStatus.Delivered,
        MessageStatus.Read -> Res.drawable.ic_status_delivered
        MessageStatus.Failed -> Res.drawable.ic_error
    }

/**
 * A file row (40 dp tile, name, "840 KB · Tap to download") and, while it moves, the transfer bar in place of the size.
 */
@Composable
private fun FileBody(body: Body.File, mine: Boolean, words: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.padding(vertical = 4.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(AppTokens.Corner.small)).background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(
                    when {
                        body.photo -> Res.drawable.ic_image
                        body.tap == FileTap.Download -> Res.drawable.ic_download
                        body.state == FileState.Broken -> Res.drawable.ic_error
                        body.state != null -> Res.drawable.ic_description
                        else -> Res.drawable.ic_attach_file
                    },
                ),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(body.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The bar says how much of the size is here.
            if (body.state == FileState.Transferring) return@Column
            val kind =
                when {
                    words != null -> words
                    body.photo -> stringResource(Res.string.chat_kind_photo)
                    body.transport != null -> transportText(body.transport!!)
                    else -> stringResource(Res.string.chat_kind_file)
                }
            Text(
                body.bytes?.let { stringResource(Res.string.chat_meta_join, bytesText(it), kind) } ?: kind,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (body.state == null || body.state == FileState.Transferring)
        body.transfer?.let { TransferBar(it, mine, spoken = body.state == null) }
}

/**
 * The transfer bar: wavy while fast transfer moves it, flat for Bluetooth and under reduce motion, with "7.6 of 18 MB ·
 * Fast transfer" or "Waiting to connect". Screen readers get "Download progress, 42 percent" when [spoken]; the row of
 * a message says it itself ([fileProgressText]).
 */
@Composable
private fun TransferBar(transfer: Transfer, mine: Boolean, spoken: Boolean) {
    val motion = rememberAppMotion()
    val percent = (transfer.progress.coerceIn(0f, 1f) * 100).toInt()
    val amount = bytesOfText(transfer.doneBytes, transfer.totalBytes)
    val label =
        stringResource(
            if (mine) Res.string.chat_progress_upload else Res.string.chat_progress_download,
            percent,
            amount,
        )
    Column(
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp).width(BubbleDefaults.MediaWidth),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val barModifier =
            Modifier.fillMaxWidth()
                .then(
                    if (spoken) Modifier.semantics { contentDescription = label } else Modifier.clearAndSetSemantics {},
                )
        if (transfer.transport == Transport.FastTransfer && !transfer.waiting && !motion.reduceMotion) {
            LinearWavyProgressIndicator(progress = { transfer.progress }, modifier = barModifier)
        } else {
            LinearProgressIndicator(progress = { transfer.progress }, modifier = barModifier)
        }
        val line =
            when {
                transfer.waiting -> stringResource(Res.string.chat_transfer_waiting)
                transfer.transport != null ->
                    stringResource(Res.string.chat_meta_join, amount, transportText(transfer.transport!!))
                else -> amount
            }
        Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clearAndSetSemantics {})
    }
}
