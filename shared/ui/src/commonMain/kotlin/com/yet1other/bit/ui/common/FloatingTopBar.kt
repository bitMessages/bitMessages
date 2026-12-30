package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The floating top bar: [navigationIcon] (a back [CircleIconButton]), [title] (usually a [FloatingTitlePill]; it gets
 * the remaining width) and [actions]. No background: content scrolls under it. Pads for the status bar and cutouts
 * ([windowInsets]).
 */
@Composable
internal fun FloatingTopBar(
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = FloatingBarDefaults.topWindowInsets,
    title: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(FloatingBarDefaults.BarPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon?.invoke()
        if (title != null) {
            Box(Modifier.weight(1f), propagateMinConstraints = true) { title() }
        } else {
            Spacer(Modifier.weight(1f))
        }
        actions()
    }
}
