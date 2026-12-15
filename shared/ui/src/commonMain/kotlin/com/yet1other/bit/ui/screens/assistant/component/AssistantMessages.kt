package com.yet1other.bit.ui.screens.assistant.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.assistant.AssistantMessageId
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.feature.assistant.AssistantComponent.Message
import com.yet1other.bit.feature.assistant.AssistantComponent.Writing
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.assistant_ai_label
import com.yet1other.bit.resources.assistant_ai_tool_label
import com.yet1other.bit.resources.assistant_new_chat_line
import com.yet1other.bit.resources.assistant_question_description
import com.yet1other.bit.resources.assistant_reply_actions
import com.yet1other.bit.resources.assistant_reply_description
import com.yet1other.bit.resources.assistant_stopped
import com.yet1other.bit.resources.assistant_try_again
import com.yet1other.bit.resources.assistant_writing
import com.yet1other.bit.resources.ic_auto_awesome
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.ic_refresh
import com.yet1other.bit.ui.screens.assistant.doneLabel
import com.yet1other.bit.ui.screens.assistant.modelName
import com.yet1other.bit.ui.screens.assistant.text
import com.yet1other.bit.ui.screens.groupchat.component.GroupBubbleDefaults
import com.yet1other.bit.ui.screens.groupchat.component.OwnBubble
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Your question: an own bubble with its time, read as "You: …, 14:02". */
@Composable
internal fun AssistantQuestion(message: Message.Question, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.assistant_question_description, message.text, message.time)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = GroupBubbleDefaults.Gap)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.End,
    ) {
        OwnBubble(text = message.text, meta = message.time)
    }
}

/**
 * An answer (AiChat): "AI · Gemini Nano" (with the tool, "AI · Gemini Nano · Summary") and the time above a
 * surface-container bubble. A stopped answer says "Stopped"; a failed one says why, in the error colour, and the
 * last failed one has Try again. Long press (and the screen reader's long click) opens "Do more with this message"
 * on an answer that has text.
 */
@Composable
internal fun AssistantReply(
    message: Message.Reply,
    canRetry: Boolean,
    onLongPressed: (AssistantMessageId) -> Unit,
    onRetryClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = replyLabel(message.model, message.tool)
    val description = stringResource(Res.string.assistant_reply_description, label, message.text, message.time)
    val actions = stringResource(Res.string.assistant_reply_actions)
    val haptics = LocalHapticFeedback.current
    val hasText = message.text.isNotBlank()
    Column(
        modifier = modifier.fillMaxWidth().padding(top = GroupBubbleDefaults.Gap),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (hasText) {
                        Modifier.pointerInput(message.id) {
                            detectTapGestures(
                                onLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressed(message.id)
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .clearAndSetSemantics {
                    contentDescription = description
                    if (hasText) {
                        onLongClick(label = actions) {
                            onLongPressed(message.id)
                            true
                        }
                    }
                },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ReplyHeader(label = label, time = message.time)
            if (hasText) AnswerBubble(message.text)
        }
        val error = message.error
        when {
            error != null -> ReplyNote(
                text = stringResource(error.text),
                error = true,
                action = if (canRetry) {
                    { RetryButton(onRetryClicked) }
                } else {
                    null
                },
            )
            message.stopped -> ReplyNote(text = stringResource(Res.string.assistant_stopped), error = false)
        }
    }
}

/** The answer being written: its text so far, or "Writing on this phone…", which screen readers hear once. */
@Composable
internal fun AssistantWriting(writing: Writing, model: BuiltInModel?, modifier: Modifier = Modifier) {
    val label = replyLabel(model, writing.tool)
    val writingText = stringResource(Res.string.assistant_writing)
    Column(
        modifier = modifier.fillMaxWidth().padding(top = GroupBubbleDefaults.Gap),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ReplyHeader(label = label, time = null)
        if (writing.text.isBlank()) {
            Text(
                text = writingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            AnswerBubble(writing.text)
        }
    }
}

/** "New chat. The assistant does not read what is above.": a centred line between the chats. */
@Composable
internal fun AssistantNewChatLine(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.assistant_new_chat_line),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = GroupBubbleDefaults.Gap * 2, bottom = GroupBubbleDefaults.Gap),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun replyLabel(model: BuiltInModel?, tool: ReplyTool?): String {
    val name = modelName(model)
    return if (tool == null) {
        stringResource(Res.string.assistant_ai_label, name)
    } else {
        stringResource(Res.string.assistant_ai_tool_label, name, stringResource(tool.doneLabel))
    }
}

@Composable
private fun ReplyHeader(label: String, time: String?) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(Res.drawable.ic_auto_awesome),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(AppTokens.Size.iconSmall),
        )
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1)
        if (time != null) Text(time, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun AnswerBubble(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .widthIn(max = AnswerMaxWidth)
            .clip(RoundedCornerShape(AppTokens.Corner.large))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun ReplyNote(text: String, error: Boolean, action: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (error) {
            Icon(
                painter = painterResource(Res.drawable.ic_error),
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(AppTokens.Size.iconSmall),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (error) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
        )
        action?.invoke()
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            painter = painterResource(Res.drawable.ic_refresh),
            contentDescription = null,
            modifier = Modifier.size(AppTokens.Size.iconSmall),
        )
        Text(stringResource(Res.string.assistant_try_again), modifier = Modifier.padding(start = 6.dp))
    }
}

/** Answers are wider than chat bubbles: they hold lists and steps. */
private val AnswerMaxWidth = 340.dp
