package com.yet1other.bit.ui.screens.call.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** What a [CallButton] does, and so how it looks (Call8 canvas). */
internal enum class CallButtonKind {
    /** A switch that is off. */
    Plain,
    /** A switch that is on. */
    On,
    /** The microphone, on. */
    Microphone,
    /** The microphone, off. */
    MicrophoneOff,
    Accept,
    /** Takes the floor of the Live call, and gives it back. */
    Talk,
    End,
}

/**
 * A round button of a call with its name under it. The corners follow the state: a switch that is on is a rounded
 * square, and a press squeezes every button.
 */
@Composable
internal fun CallButton(
    icon: DrawableResource,
    label: String,
    kind: CallButtonKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: DpSize = CallButtonDefaults.Small,
    /** What a screen reader says, where [label] is short of it. */
    description: String = label,
    /** Null for a button that is no switch. */
    isOn: Boolean? = null,
    enabled: Boolean = true,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val motion = rememberAppMotion()
    val corner by
        animateDpAsState(
            if (pressed && !motion.reduceMotion) CallButtonDefaults.PressedCorner else kind.corner(size),
            motion.fastSpatial(),
        )
    val (container, content) = if (enabled) kind.colors() else disabledColors()
    val background by animateColorAsState(container, motion.fastEffects())
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Column(
        modifier.widthIn(min = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(size)
                .focusRing(focused, shape, MaterialTheme.colorScheme.primary)
                .clip(shape)
                .background(background)
                .pressable(isOn, interactions, enabled, onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(if (size.height > CallButtonDefaults.Small.height) 32.dp else 24.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

internal object CallButtonDefaults {
    val Small = DpSize(56.dp, 56.dp)

    /** The main one of a dock. */
    val Big = DpSize(88.dp, 72.dp)

    /** Decline and Accept. */
    val Wide = DpSize(128.dp, 80.dp)
    val PressedCorner = 14.dp
}

@Composable
private fun Modifier.pressable(
    isOn: Boolean?,
    interactions: MutableInteractionSource,
    enabled: Boolean,
    onClick: () -> Unit,
): Modifier =
    if (isOn == null) {
        clickable(interactions, ripple(), enabled, role = Role.Button, onClick = onClick)
    } else {
        toggleable(isOn, interactions, ripple(), enabled, role = Role.Switch, onValueChange = { onClick() })
    }

private fun CallButtonKind.corner(size: DpSize): Dp =
    when (this) {
        CallButtonKind.On -> 18.dp
        CallButtonKind.MicrophoneOff -> 24.dp
        else -> size.height / 2
    }

@Composable
private fun disabledColors(): Pair<Color, Color> =
    MaterialTheme.colorScheme.run { surfaceContainerHighest to onSurfaceVariant }

@Composable
private fun CallButtonKind.colors(): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (this) {
        CallButtonKind.Plain -> colors.surfaceContainerHighest to colors.onSurface
        CallButtonKind.On -> colors.secondaryContainer to colors.onSecondaryContainer
        CallButtonKind.Microphone,
        CallButtonKind.Accept -> colors.primary to colors.onPrimary
        CallButtonKind.MicrophoneOff -> colors.inverseSurface to colors.inverseOnSurface
        CallButtonKind.Talk -> colors.tertiary to colors.onTertiary
        CallButtonKind.End -> colors.error to colors.onError
    }
}
