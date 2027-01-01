package com.yet1other.bit.ui.screens.call.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/** What [CallOverlay] shows of a call, whoever it is with. */
internal interface CallFace {
    /** The page; otherwise the strip, and the tile too if it [hasTile]. */
    val isOpen: Boolean
    val hasTile: Boolean

    @Composable fun Page(modifier: Modifier)

    @Composable fun Strip()

    /** [top]: what the tile keeps free above it at first. */
    @Composable fun Tile(top: Dp, modifier: Modifier)
}
