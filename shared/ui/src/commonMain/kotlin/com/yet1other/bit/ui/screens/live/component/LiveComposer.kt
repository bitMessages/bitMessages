package com.yet1other.bit.ui.screens.live.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.live.LiveComponent.Composer
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_send
import com.yet1other.bit.resources.live_composer_left
import com.yet1other.bit.resources.live_composer_not_sent
import com.yet1other.bit.resources.live_composer_placeholder
import com.yet1other.bit.resources.live_counter_hint
import com.yet1other.bit.resources.live_counter_hint_over
import com.yet1other.bit.resources.live_counter_left
import com.yet1other.bit.resources.live_counter_over
import com.yet1other.bit.resources.live_counter_over_description
import com.yet1other.bit.resources.live_reply_cancel
import com.yet1other.bit.resources.live_send
import com.yet1other.bit.resources.live_you
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingComposerBar
import com.yet1other.bit.ui.common.FloatingComposerField
import com.yet1other.bit.ui.screens.groupchat.component.ComposerCounter
import com.yet1other.bit.ui.screens.groupchat.component.ReplyPreview
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Live area composer (Live.dc.html, Composer-states): the field "Message everyone in this area" and Send
 * ("Send to everyone in this area": tonal while empty, filled with text, off when [Composer.canSend] is false).
 * No attach and no mic: Live messages are text only. After you left the area ([left]) the pill says "You can read
 * this history. Sending is off until you are back in the area." and the field is off. The counter shows from 80 %
 * of the 500-byte packet, with "Live messages fit one packet." or, over it, "Too long for the Live area. Shorten
 * it." in the error colour. A send nobody took keeps its text, with "Not sent. Nobody is in range right now."
 */
@Composable
internal fun LiveComposer(
    composer: Composer,
    left: Boolean,
    onTextChanged: (String) -> Unit,
    onSendClicked: () -> Unit,
    onReplyCancelled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reply = composer.replyTo
    val counter = composer.counter
    val placeholder = stringResource(Res.string.live_composer_placeholder)
    val you = stringResource(Res.string.live_you)
    FloatingComposerBar(
        modifier = modifier,
        actions = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_send),
                contentDescription = stringResource(Res.string.live_send),
                onClick = onSendClicked,
                enabled = composer.canSend,
                style = if (composer.text.isNotBlank()) CircleIconButtonStyle.Filled else CircleIconButtonStyle.Tonal,
            )
        },
    ) {
        FloatingComposerField(
            value = composer.text,
            onValueChange = onTextChanged,
            placeholder = placeholder,
            accessibilityLabel = placeholder,
            enabled = !left,
            top = if (left || composer.notSent || reply != null) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (left) {
                            Text(
                                text = stringResource(Res.string.live_composer_left),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        if (composer.notSent) {
                            Text(
                                text = stringResource(Res.string.live_composer_not_sent),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        if (reply != null) {
                            ReplyPreview(
                                from = reply.from ?: you,
                                text = reply.text,
                                cancelLabel = stringResource(Res.string.live_reply_cancel),
                                onCancel = onReplyCancelled,
                            )
                        }
                    }
                }
            } else {
                null
            },
            bottom = if (counter != null) {
                { LiveCounter(counter) }
            } else {
                null
            },
        )
    }
}

/** "65 left" with "Live messages fit one packet.", or "−9" with "Too long for the Live area. Shorten it." in error. */
@Composable
private fun LiveCounter(counter: Int) {
    val over = counter < 0
    val left = stringResource(Res.string.live_counter_left, counter.coerceAtLeast(0))
    val overHint = stringResource(Res.string.live_counter_hint_over)
    val description = if (over) {
        pluralStringResource(Res.plurals.live_counter_over_description, -counter, -counter)
    } else {
        left
    }
    // Announced when it appears, at 0 and when it goes over, not on every key (Limits board).
    val firstLeft = stringResource(Res.string.live_counter_left, remember { counter.coerceAtLeast(0) })
    ComposerCounter(
        count = if (over) stringResource(Res.string.live_counter_over, -counter) else left,
        countDescription = description,
        hint = if (over) overHint else stringResource(Res.string.live_counter_hint),
        error = over,
        announcement = when {
            over -> overHint
            counter == 0 -> left
            else -> firstLeft
        },
    )
}
