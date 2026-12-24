package com.yet1other.bit.ui.screens.groupchat.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import com.yet1other.bit.feature.groupchat.GroupComponent
import com.yet1other.bit.feature.groupchat.GroupComponent.Delivery
import com.yet1other.bit.feature.groupchat.GroupComponent.Message
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.group_message_actions
import com.yet1other.bit.resources.group_message_incoming_description
import com.yet1other.bit.resources.group_message_own_description
import com.yet1other.bit.resources.group_message_reply
import com.yet1other.bit.resources.group_quote_description
import com.yet1other.bit.resources.group_send_again
import com.yet1other.bit.resources.group_you
import com.yet1other.bit.resources.ic_send
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp

/**
 * One row of the group message list: a text bubble (incoming with its run header, or own with the delivery note
 * and Send again), an album, or a system line. Long press opens the message actions, a swipe to the left
 * replies; screen readers get one element per message with Reply as an action.
 */
@Composable
internal fun GroupMessageItem(
    message: Message,
    component: GroupComponent,
    modifier: Modifier = Modifier,
) {
    when (message) {
        is Message.Text -> TextMessage(message, component, modifier)
        is Message.Album -> AlbumMessage(message, component, modifier)
        is Message.Event -> SystemLine(
            icon = groupEventIcon(message.event),
            text = groupEventText(message.event),
            modifier = modifier.padding(top = GroupBubbleDefaults.Gap),
        )
    }
}

@Composable
private fun TextMessage(message: Message.Text, component: GroupComponent, modifier: Modifier) {
    val sender = message.sender
    val mine = sender == null
    val you = stringResource(Res.string.group_you)
    val quote = message.quote
    val quoteFrom = quote?.let { it.from ?: you }
    val base = when {
        sender != null -> stringResource(Res.string.group_message_incoming_description, sender.nickname, message.text, message.time)
        message.delivery != null -> stringResource(
            Res.string.group_message_own_description,
            message.text,
            message.time,
            deliveryDescription(message.delivery!!),
        )
        else -> stringResource(Res.string.group_message_incoming_description, you, message.text, message.time)
    }
    val description = if (quote != null) {
        "$base. ${stringResource(Res.string.group_quote_description, quoteFrom!!, quote.text)}"
    } else {
        base
    }
    val note = message.delivery?.let { deliveryNoteText(it) }
    val failed = message.delivery?.status == Delivery.Status.Failed
    val haptics = LocalHapticFeedback.current
    val replyLabel = stringResource(Res.string.group_message_reply)
    val actionsLabel = stringResource(Res.string.group_message_actions)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (message.joinPrevious) GroupBubbleDefaults.RunGap else GroupBubbleDefaults.Gap),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        SwipeToReply(onReply = { component.onSwipedToReply(message.key) }) {
            Column(
                modifier = Modifier.messageGestures(message, component, description, replyLabel, actionsLabel, haptics),
                horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(if (mine) 4.dp else GroupBubbleDefaults.RunGap),
            ) {
                if (sender != null && !message.joinPrevious) {
                    SenderHeader(sender.initial, sender.colorIndex, sender.nickname, message.time)
                }
                if (quote != null) QuoteBlock(from = quoteFrom!!, text = quote.text)
                if (sender != null) {
                    IncomingBubble(message.text, joinNext = message.joinNext)
                } else {
                    val status = message.delivery?.status
                    OwnBubble(
                        text = message.text,
                        meta = message.time,
                        statusIcon = status?.let { deliveryIcon(it) },
                        statusTint = if (status == Delivery.Status.Failed) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                }
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (failed) SendAgainButton(onClick = { component.onSendAgainClicked(message.key) })
    }
}

@Composable
private fun AlbumMessage(album: Message.Album, component: GroupComponent, modifier: Modifier) {
    val sender = album.sender
    val mine = sender == null
    val note = album.delivery?.let { deliveryNoteText(it) }
    val replyLabel = stringResource(Res.string.group_message_reply)
    Column(
        modifier = modifier.fillMaxWidth().padding(top = GroupBubbleDefaults.Gap),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(GroupBubbleDefaults.RunGap),
    ) {
        if (sender != null) SenderHeader(sender.initial, sender.colorIndex, sender.nickname, time = null)
        SwipeToReply(onReply = { component.onSwipedToReply(album.key) }) {
            GroupAlbum(
                album = album,
                onOpen = { component.onPhotoClicked(album.key, it) },
                onDownload = { component.onPhotoDownloadClicked(album.key, it) },
                onCancel = { component.onPhotoCancelClicked(album.key, it) },
                onRetry = { component.onPhotoRetryClicked(album.key, it) },
                onLongPress = { component.onMessageLongPressed(album.key) },
                extraActions = listOf(CustomAccessibilityAction(replyLabel) { component.onSwipedToReply(album.key); true }),
            )
        }
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (album.delivery?.status == Delivery.Status.Failed) {
            SendAgainButton(onClick = { component.onSendAgainClicked(album.key) })
        }
    }
}

/**
 * Tap opens the message actions, as in the 1:1 chat and Telegram; long press (with a haptic) does too, since group
 * chats have no selection mode yet. Screen readers get [description], Reply and the actions.
 */
private fun Modifier.messageGestures(
    message: Message,
    component: GroupComponent,
    description: String,
    replyLabel: String,
    actionsLabel: String,
    haptics: HapticFeedback,
): Modifier = this
    .pointerInput(message.key) {
        detectTapGestures(
            onTap = { component.onMessageLongPressed(message.key) },
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                component.onMessageLongPressed(message.key)
            },
        )
    }
    .clearAndSetSemantics {
        contentDescription = description
        customActions = listOf(CustomAccessibilityAction(replyLabel) { component.onSwipedToReply(message.key); true })
        onClick(label = actionsLabel) {
            component.onMessageLongPressed(message.key)
            true
        }
        onLongClick(label = actionsLabel) {
            component.onMessageLongPressed(message.key)
            true
        }
    }

/** "Send again" under a failed own message (text button with the send icon). */
@Composable
private fun SendAgainButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
        Icon(painterResource(Res.drawable.ic_send), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(stringResource(Res.string.group_send_again), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}
