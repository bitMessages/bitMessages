package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_end_label
import com.yet1other.bit.resources.call_mute
import com.yet1other.bit.resources.call_strip_open
import com.yet1other.bit.resources.call_unmute
import com.yet1other.bit.resources.ic_call_end_filled
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.resources.ic_graphic_eq_filled
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.resources.ic_warning
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The strip on top of the app while the page of the call is minimized: a tap opens the page. */
@Composable
internal fun CallStrip(
    text: String,
    /** How long they talk, or what the call waits for. */
    status: String,
    description: String,
    weak: Boolean,
    onClick: () -> Unit,
    /** Null once it is over. */
    onEndClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
    endLabel: String = stringResource(Res.string.call_end_label),
    speaking: Boolean = false,
    color: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    /** What the user does to the microphone. */
    microphoneButton: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (weak) colors.errorContainer else color,
        contentColor = if (weak) colors.onErrorContainer else contentColor,
    ) {
        Row(Modifier.heightIn(min = CallStripDefaults.Height), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .heightIn(min = CallStripDefaults.Height)
                    .clickable(
                        onClickLabel = stringResource(Res.string.call_strip_open),
                        role = Role.Button,
                        onClick = onClick,
                    )
                    .clearAndSetSemantics { contentDescription = description }
                    .padding(start = 16.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(
                        when {
                            weak -> Res.drawable.ic_warning
                            speaking -> Res.drawable.ic_graphic_eq_filled
                            else -> Res.drawable.ic_call_filled
                        },
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(AppTokens.Size.iconMedium),
                )
                Text(
                    text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(status, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
            microphoneButton()
            if (onEndClicked != null) {
                StripButton(Res.drawable.ic_call_end_filled, endLabel, onEndClicked)
            }
        }
    }
}

internal object CallStripDefaults {
    val Height = 44.dp
}

/** Turns the microphone off, and on again. */
@Composable
internal fun StripMuteButton(muted: Boolean, onClick: () -> Unit) {
    StripButton(
        icon = if (muted) Res.drawable.ic_mic_off else Res.drawable.ic_mic,
        label = stringResource(if (muted) Res.string.call_unmute else Res.string.call_mute),
        onClick = onClick,
    )
}

/** A button of a [CallStrip], as high as the strip is. */
@Composable
internal fun StripButton(icon: DrawableResource, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 48.dp, height = CallStripDefaults.Height)
            .clickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = label, Modifier.size(AppTokens.Size.icon))
    }
}

@Preview
@Composable
private fun CallStripLightPreview() {
    AppTheme(darkTheme = false) { PreviewStrip(weak = false) }
}

@Preview
@Composable
private fun CallStripDarkPreview() {
    AppTheme(darkTheme = true) { PreviewStrip(weak = true) }
}

@Composable
private fun PreviewStrip(weak: Boolean) {
    CallStrip("Mariam", "2:14", "Call with Mariam, 2:14", weak, {}, {}) { StripMuteButton(muted = false) {} }
}
