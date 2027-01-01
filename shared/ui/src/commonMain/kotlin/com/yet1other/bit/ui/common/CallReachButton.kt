package com.yet1other.bit.ui.common

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_button_dimmed
import com.yet1other.bit.resources.ic_call
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The phone beside a person or in a chat. Dimmed while [reach] is in the way, but never off: a tap says why. The caller
 * leaves it out for [CallReach.Off].
 */
@Composable
internal fun CallReachButton(
    reach: CallReach,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    elevated: Boolean = true,
) {
    val ready = reach == CallReach.Ready
    val dimmed = stringResource(Res.string.call_button_dimmed)
    CircleIconButton(
        onClick = onClick,
        modifier = modifier.semantics { if (!ready) stateDescription = dimmed },
        style = if (ready) CircleIconButtonStyle.Tonal else CircleIconButtonStyle.Surface,
        elevated = elevated,
    ) {
        Icon(
            painterResource(Res.drawable.ic_call),
            contentDescription = description,
            tint =
                if (ready) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIMMED),
        )
    }
}

private const val DIMMED = 0.5f
