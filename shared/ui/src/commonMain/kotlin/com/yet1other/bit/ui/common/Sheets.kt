package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.yet1other.bit.resources.ReducedMotionScheme

/** A modal sheet state that opens fully (no half-open stop): the design's sheets are short. */
@Composable
internal fun rememberAppSheetState(): SheetState =
    rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

/**
 * The app's modal bottom sheet (network, pairing, attachments, reactions): M3 sheet with the drag handle
 * and the 32% scrim. Slides up on the theme's motion; under reduce motion it appears in place with a
 * 100 ms fade (A11y-motion canvas). Show it with `if (open)`; dismiss through [onDismissRequest].
 */
@Composable
internal fun AppModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberAppSheetState(),
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = rememberAppMotion()
    val alpha = remember { Animatable(if (motion.reduceMotion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (alpha.value < 1f) alpha.animateTo(1f, tween(ReducedMotionScheme.FastFadeMillis, easing = LinearEasing))
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier
            .statusBarsPadding()
            .graphicsLayer { this.alpha = alpha.value },
        sheetState = sheetState,
        dragHandle = dragHandle,
        content = content,
    )
}
