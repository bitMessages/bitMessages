package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalDarkTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** One line of a call in a pill: what protects it, or what is wrong with it. */
@Composable
internal fun CallChip(icon: DrawableResource, text: String, modifier: Modifier = Modifier, bad: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CornerOfOneLine),
        color = if (bad) colors.errorContainer else callControlColor(),
        contentColor = if (bad) colors.onErrorContainer else colors.onSurfaceVariant,
    ) {
        Row(
            Modifier.heightIn(min = 32.dp).padding(start = 10.dp, top = 6.dp, end = 14.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(AppTokens.Size.iconMedium))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** What floats over the colour of a call: the chips and the round buttons on top. */
@Composable
internal fun callControlColor(): Color =
    if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerHigh
    else MaterialTheme.colorScheme.surfaceContainerLowest

/** Round ends for one line; large text takes more lines, and a bigger corner would cut into them. */
private val CornerOfOneLine = 20.dp
