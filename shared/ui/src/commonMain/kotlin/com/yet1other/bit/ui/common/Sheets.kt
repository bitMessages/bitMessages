package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.ReducedMotionScheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_close
import org.jetbrains.compose.resources.painterResource

/** A modal sheet state that opens fully (no half-open stop): the design's sheets are short. */
@Composable
internal fun rememberAppSheetState(): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

/**
 * The app's modal bottom sheet (network, pairing, attachments, reactions): M3 sheet with the drag handle and the 32%
 * scrim. Slides up on the theme's motion; under reduce motion it appears in place with a 100 ms fade (A11y-motion
 * canvas). Show it with `if (open)`; dismiss through [onDismissRequest].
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
        modifier = modifier.statusBarsPadding().graphicsLayer { this.alpha = alpha.value },
        sheetState = sheetState,
        dragHandle = dragHandle,
        content = content,
    )
}

/**
 * A sheet that a component keeps in its `ChildSlot`: it also goes down on the theme's motion when [sheet] becomes null,
 * on Close or once its work is done. Meanwhile its component is gone already, so it is only a picture: nothing in it
 * can be pressed.
 */
@Composable
internal fun <T : Any> AppSheetSlot(
    sheet: T?,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    var shown by remember { mutableStateOf(sheet) }
    if (sheet != null && sheet !== shown) shown = sheet
    val last = shown ?: return
    val state = rememberAppSheetState()
    LaunchedEffect(sheet == null) {
        if (sheet == null) {
            state.hide()
            shown = null
        } else if (state.targetValue == SheetValue.Hidden) {
            state.show() // Opened again while it was going down.
        }
    }
    AppModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.padding(top = 8.dp),
        sheetState = state,
        dragHandle = { SheetHandle() },
    ) {
        Column(if (sheet == null) Modifier.clearAndSetSemantics {}.refuseTouches() else Modifier) { content(last) }
    }
}

/** 32 x 4 dp in a row of 24 dp (r7.css). */
@Composable
internal fun SheetHandle() {
    Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 32.dp, height = 4.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
    }
}

/**
 * The first row of a sheet: Close, or the arrow to the step before with [back], the title and what stands at its end.
 */
@Composable
internal fun SheetHead(
    title: String,
    buttonLabel: String,
    onButtonClick: () -> Unit,
    modifier: Modifier = Modifier,
    back: Boolean = false,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onButtonClick, modifier = Modifier.size(AppTokens.Size.touchTarget)) {
            Icon(
                painterResource(if (back) Res.drawable.ic_arrow_back else Res.drawable.ic_close),
                contentDescription = buttonLabel,
            )
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
        end?.invoke()
    }
}

/** Nothing below it can be pressed: what it covers is only a picture by now. */
internal fun Modifier.refuseTouches(): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
