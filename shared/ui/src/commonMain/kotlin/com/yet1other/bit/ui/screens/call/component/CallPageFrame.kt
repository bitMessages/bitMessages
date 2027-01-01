package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_minimize
import com.yet1other.bit.resources.call_open_chat
import com.yet1other.bit.resources.ic_chat_bubble
import com.yet1other.bit.resources.ic_keyboard_arrow_down
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingBarDefaults
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * What every page of a call has (Call8 canvas): the [tint], and on top the buttons that make it small and open the
 * chat, with the [title] between them. A screen reader says [announcement] when it changes.
 */
@Composable
internal fun CallPageFrame(
    tint: Color,
    /** False when there is nothing to come back to. */
    hasTopButtons: Boolean,
    onMinimize: () -> Unit,
    onChat: () -> Unit,
    announcement: String,
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().background(tint.copy(alpha = TINT_ALPHA)))
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopRow(hasTopButtons, onMinimize, onChat, title)
            content()
        }
        Announcement(announcement)
    }
}

/** It keeps its room while it has no buttons, so nothing jumps. */
@Composable
private fun TopRow(hasButtons: Boolean, onMinimize: () -> Unit, onChat: () -> Unit, title: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = FloatingBarDefaults.BarPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hasButtons) {
            CircleIconButton(
                painterResource(Res.drawable.ic_keyboard_arrow_down),
                stringResource(Res.string.call_minimize),
                onMinimize,
                style = CircleIconButtonStyle.Surface,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { title() }
            CircleIconButton(
                painterResource(Res.drawable.ic_chat_bubble),
                stringResource(Res.string.call_open_chat),
                onChat,
                style = CircleIconButtonStyle.Surface,
            )
        }
    }
}

/** Without the clock of the page, which would make a screen reader talk every second. */
@Composable
private fun Announcement(text: String) {
    Box(
        Modifier.size(1.dp).semantics {
            contentDescription = text
            liveRegion = LiveRegionMode.Assertive
        },
    )
}

private const val TINT_ALPHA = 0.5f
