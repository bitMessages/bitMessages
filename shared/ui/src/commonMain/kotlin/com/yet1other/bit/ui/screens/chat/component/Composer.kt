package com.yet1other.bit.ui.screens.chat.component

import com.yet1other.bit.resources.saved_composer_hint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.ChatComponent.Composer
import com.yet1other.bit.feature.chat.ChatComponent.Counter
import com.yet1other.bit.feature.chat.ChatComponent.Quote
import com.yet1other.bit.feature.chat.ChatComponent.Voice
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.FloatingComposerBar
import com.yet1other.bit.ui.common.FloatingComposerField
import com.yet1other.bit.ui.common.FloatingComposerSurface
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The floating composer: Attach (when [Composer.canAttach]), the field (reply preview above the text, byte
 * counter below it), and Send while there is text, else the mic. Placeholder "Message (goes to Outbox)" while
 * the peer is out of range. [micModifier] goes on the mic when voice is available: the hold gesture
 * (VoiceRecorder.kt) starts there. With a hardware keyboard, Ctrl+Enter (Cmd+Enter on an iPad) sends when Send
 * could; a plain Enter stays a new line, as on the phone.
 *
 * [words] name whom the text is for. Out of the Live area the field is off and keeps its text ([Composer.outOfArea]); a send
 * nobody took says so above the text ([Composer.notSent]). A chat that takes no voice ([Voice.None]) shows Send at all times.
 *
 * The emoji button at the field's end opens the emoji section ([emojiOpen]) in the keyboard's place; it then shows a
 * keyboard icon that brings the keyboard back. Opening the section takes focus from the field, so a tap on the field
 * focuses it again and [onFocused] closes the section. [windowInsets] are the bar's (no bottom inset while the
 * section is open, since the section pads for the navigation bar).
 */
@Composable
internal fun ChatComposer(
    composer: Composer,
    words: ComposerWords,
    peerName: String,
    onTextChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onAttachClick: () -> Unit,
    onMicPress: () -> Unit,
    onReplyCancel: () -> Unit,
    modifier: Modifier = Modifier,
    micModifier: Modifier = Modifier,
    emojiOpen: Boolean = false,
    onEmojiClick: () -> Unit = {},
    onFocused: () -> Unit = {},
    onCursorChange: (start: Int, end: Int) -> Unit = { _, _ -> },
    windowInsets: WindowInsets = FloatingBarDefaults.bottomWindowInsets,
) {
    val reply = composer.reply
    val counter = composer.counter
    // The field owns its cursor; a text that came from elsewhere (the emoji section, Send) moves it along.
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(composer.text, TextRange(composer.text.length)))
    }
    val field = if (typed.text == composer.text) {
        typed
    } else {
        TextFieldValue(composer.text, TextRange(cursorAfter(typed.text, typed.selection.max, composer.text)))
    }
    SideEffect { if (typed != field) typed = field }
    LaunchedEffect(field.text, field.selection) { onCursorChange(field.selection.min, field.selection.max) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    FloatingComposerBar(
        modifier = modifier,
        windowInsets = windowInsets,
        actions = {
            SendOrMic(
                showSend = composer.text.isNotEmpty() || composer.voice == Voice.None,
                canSend = composer.canSend,
                label = if (counter?.over == true) stringResource(Res.string.chat_send_too_long) else words.send,
                voice = composer.voice,
                onSendClick = onSendClick,
                onMicPress = onMicPress,
                micModifier = micModifier,
            )
        },
        field = {
            FloatingComposerField(
                value = field,
                onValueChange = { next ->
                    val changed = next.text != typed.text
                    typed = next
                    if (changed) onTextChange(next.text)
                    onCursorChange(next.selection.min, next.selection.max)
                },
                placeholder = words.hint,
                accessibilityLabel = words.label,
                enabled = !composer.outOfArea,
                textFieldModifier = Modifier
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .onPreviewKeyEvent { event ->
                        if (!event.isSendShortcut()) return@onPreviewKeyEvent false
                        if (composer.canSend) onSendClick()
                        true
                    },
                trailing = if (composer.outOfArea && !emojiOpen) null else ({
                    EmojiToggle(
                        open = emojiOpen,
                        onClick = {
                            if (emojiOpen) {
                                onEmojiClick()
                                focusRequester.requestFocus()
                                keyboard?.show()
                            } else {
                                keyboard?.hide()
                                focusManager.clearFocus()
                                onEmojiClick()
                            }
                        },
                    )
                }),
                leading = if (composer.canAttach) {
                    {
                        IconButton(onClick = onAttachClick) {
                            Icon(
                                painterResource(Res.drawable.ic_attach_file),
                                contentDescription = stringResource(Res.string.chat_attach),
                                modifier = Modifier.size(AppTokens.Size.icon),
                            )
                        }
                    }
                } else {
                    null
                },
                top = if (reply != null || composer.outOfArea || composer.notSent) {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (composer.outOfArea) ComposerNote(stringResource(Res.string.live_composer_left), error = false)
                            if (composer.notSent) ComposerNote(stringResource(Res.string.live_composer_not_sent), error = true)
                            if (reply != null) ReplyPreview(reply, peerName, onReplyCancel)
                        }
                    }
                } else {
                    null
                },
                bottom = if (counter != null) {
                    { ByteCounter(counter, words) }
                } else {
                    null
                },
            )
        },
    )
}

/**
 * Where the cursor goes when [old], with its cursor at [cursor], became [new] without the field: what follows the
 * cursor stays after it, so it lands behind an emoji put there or where one was deleted. Any other text: the end.
 */
internal fun cursorAfter(old: String, cursor: Int, new: String): Int {
    val tail = old.substring(cursor.coerceIn(0, old.length))
    return if (new.endsWith(tail)) new.length - tail.length else new.length
}

/** The smile, or the keyboard while the emoji section is open. */
@Composable
private fun EmojiToggle(open: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painterResource(if (open) Res.drawable.ic_keyboard else Res.drawable.ic_sentiment_satisfied),
            contentDescription = stringResource(if (open) Res.string.chat_emoji_keyboard else Res.string.chat_emoji_open),
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
}

/** Ctrl+Enter or Cmd+Enter, on key down. */
internal fun KeyEvent.isSendShortcut(): Boolean =
    type == KeyEventType.KeyDown && (key == Key.Enter || key == Key.NumPadEnter) && (isCtrlPressed || isMetaPressed)

/**
 * Send (filled) while there is text, the mic (tonal) otherwise. The mic leaves with fast effects to 60 %, Send
 * comes in on the expressive fast spring from 60 %; under reduce motion they swap at once.
 */
@Composable
private fun SendOrMic(
    showSend: Boolean,
    canSend: Boolean,
    label: String,
    voice: Voice,
    onSendClick: () -> Unit,
    onMicPress: () -> Unit,
    micModifier: Modifier,
) {
    val motion = rememberAppMotion()
    AnimatedContent(
        targetState = showSend,
        transitionSpec = {
            if (motion.reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (scaleIn(motion.fastSpatial(), initialScale = 0.6f) + fadeIn(motion.fastEffects())) togetherWith
                    (scaleOut(motion.fastEffects(), targetScale = 0.6f) + fadeOut(motion.fastEffects()))
            }
        },
        label = "sendOrMic",
    ) { send ->
        if (send) {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_send),
                contentDescription = label,
                onClick = onSendClick,
                enabled = canSend,
                style = CircleIconButtonStyle.Filled,
            )
        } else {
            MicButton(voice, onMicPress, micModifier)
        }
    }
}

/**
 * The mic. [Voice.Available]: pressing it starts the recorder (the hold gesture lives in [modifier]); screen
 * readers double tap it. [Voice.NotAvailable] (ADR-017): drawn disabled; a tap or long press shows the
 * "Voice messages are not available yet" tooltip.
 */
@Composable
private fun MicButton(voice: Voice, onMicPress: () -> Unit, modifier: Modifier) {
    when (voice) {
        Voice.None -> Unit
        Voice.Available -> CircleIconButton(
            painter = painterResource(Res.drawable.ic_mic),
            contentDescription = stringResource(Res.string.chat_record_voice),
            onClick = onMicPress,
            modifier = modifier,
        )
        Voice.NotAvailable -> {
            val tooltip = rememberTooltipState(isPersistent = false)
            val scope = rememberCoroutineScope()
            val label = stringResource(Res.string.chat_voice_unavailable_label)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(stringResource(Res.string.chat_voice_unavailable)) } },
                state = tooltip,
            ) {
                Box(
                    modifier = Modifier
                        .pointerInput(Unit) { detectTapGestures(onTap = { scope.launch { tooltip.show() } }) }
                        .clearAndSetSemantics {
                            contentDescription = label
                            role = Role.Button
                            disabled()
                            onClick { scope.launch { tooltip.show() }; true }
                        },
                ) {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_mic),
                        contentDescription = null,
                        onClick = {},
                        enabled = false,
                    )
                }
            }
        }
    }
}

/** A line above the text: why sending is off, or that nobody took it. */
@Composable
private fun ComposerNote(text: String, error: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) colors.error else colors.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** "Replying to Sam": reply icon and who in primary, one line of the original, and Cancel reply (xs). */
@Composable
private fun ReplyPreview(reply: Quote, peerName: String, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val who = reply.who(peerName)
    val text = bodySummary(reply.body)
    val label = stringResource(Res.string.chat_replying_to, who, text)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(AppTokens.Corner.medium))
            .background(colors.surfaceContainerHighest)
            .padding(start = 8.dp, top = 4.dp, end = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(Res.drawable.ic_reply),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
            Column(Modifier.weight(1f)) {
                QuoteWho(reply, peerName, colors.primary)
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
            Icon(
                painterResource(Res.drawable.ic_close),
                contentDescription = stringResource(Res.string.chat_cancel_reply),
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
    }
}

/**
 * From 80 % of the limit: "312 left", or "−24" in the error colour with "Too long to send. Shorten it or send
 * it in two parts." (Limits). Read politely as it changes.
 */
@Composable
private fun ByteCounter(counter: Counter, words: ComposerWords) {
    val colors = MaterialTheme.colorScheme
    val spoken = if (counter.over) {
        spokenLine(
            pluralStringResource(Res.plurals.chat_counter_over_label, -counter.left, -counter.left),
            words.tooLong,
        )
    } else {
        pluralStringResource(Res.plurals.chat_counter_left_label, counter.left, counter.left)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clearAndSetSemantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (counter.over) {
            Text(
                words.tooLong,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                words.limitHint.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = if (counter.over) {
                stringResource(Res.string.chat_counter_over, -counter.left)
            } else {
                stringResource(Res.string.chat_counter_left, counter.left)
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (counter.over) colors.error else colors.onSurfaceVariant,
        )
    }
}

/** "You blocked Sam": in place of the composer, with Unblock (tonal, small). */
@Composable
internal fun BlockedComposer(peerName: String, onUnblockClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingComposerBar(modifier = modifier) {
        FloatingComposerSurface {
            Icon(
                painterResource(Res.drawable.ic_block),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon).align(Alignment.Top),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(stringResource(Res.string.chat_blocked_title, peerName), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(Res.string.chat_blocked_body, peerName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onUnblockClick,
                contentPadding = ButtonDefaults.SmallContentPadding,
            ) {
                Text(stringResource(Res.string.chat_unblock))
            }
        }
    }
}
