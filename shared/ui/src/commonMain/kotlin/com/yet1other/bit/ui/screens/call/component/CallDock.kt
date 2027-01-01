package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_controls
import com.yet1other.bit.resources.call_mute
import com.yet1other.bit.resources.call_speaker
import com.yet1other.bit.resources.call_unmute
import com.yet1other.bit.resources.ic_hearing
import com.yet1other.bit.resources.ic_mic_filled
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.resources.ic_volume_up
import org.jetbrains.compose.resources.stringResource

/** The panel at the bottom of a call with its buttons. */
@Composable
internal fun CallDock(modifier: Modifier = Modifier, buttons: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(Res.string.call_controls)
    Surface(
        modifier =
            modifier.fillMaxWidth().semantics {
                isTraversalGroup = true
                paneTitle = label
            },
        shape = RoundedCornerShape(36.dp),
        color = if (LocalDarkTheme.current) colors.surfaceContainer else colors.surfaceContainerLowest,
        shadowElevation = AppTokens.Elevation.level1,
    ) {
        Row(
            Modifier.padding(start = 8.dp, top = 16.dp, end = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
            content = buttons,
        )
    }
}

internal object CallDockDefaults {
    val MaxWidth = 480.dp
}

/** Mute. */
@Composable
internal fun MicrophoneButton(muted: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CallButton(
        icon = if (muted) Res.drawable.ic_mic_off else Res.drawable.ic_mic_filled,
        label = stringResource(if (muted) Res.string.call_unmute else Res.string.call_mute),
        kind = if (muted) CallButtonKind.MicrophoneOff else CallButtonKind.Microphone,
        onClick = onClick,
        modifier = modifier,
        size = CallButtonDefaults.Big,
        description = stringResource(Res.string.call_mute),
        isOn = muted,
    )
}

/** The loudspeaker, or the earpiece while it is off. */
@Composable
internal fun SpeakerButton(on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CallButton(
        icon = if (on) Res.drawable.ic_volume_up else Res.drawable.ic_hearing,
        label = stringResource(Res.string.call_speaker),
        kind = if (on) CallButtonKind.On else CallButtonKind.Plain,
        onClick = onClick,
        modifier = modifier,
        isOn = on,
    )
}
