package com.yet1other.bit.ui.screens.call.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_strip_open
import com.yet1other.bit.resources.call_tile_hide
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The small call that floats over the app. It can be dragged and goes to the nearest side on its own; thrown over a
 * side it is gone ([onDropped]). Its place lives as long as it is shown. [top]: what it keeps free above it at first.
 */
@Composable
internal fun CallTile(
    description: String,
    onClick: () -> Unit,
    onDropped: () -> Unit,
    top: Dp,
    modifier: Modifier = Modifier,
    speaking: Boolean = false,
    color: Color = callControlColor(),
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        val motion = rememberAppMotion()
        val scope = rememberCoroutineScope()
        val area =
            with(LocalDensity.current) {
                TileArea(
                    width = constraints.maxWidth.toFloat(),
                    height = constraints.maxHeight.toFloat(),
                    tile = CallTileDefaults.Size.toSize(),
                    margin = CallTileDefaults.Margin.toPx(),
                )
            }
        val firstPlace = with(LocalDensity.current) { area.settled(Offset(area.width, top.toPx())) }
        val place = remember { Animatable(firstPlace, Offset.VectorConverter) }
        LaunchedEffect(area) { place.snapTo(area.settled(place.value)) } // The phone was turned.
        val currentArea by rememberUpdatedState(area)
        val currentDropped by rememberUpdatedState(onDropped)
        fun settle() {
            val side = currentArea.thrownTo(place.value)
            scope.launch {
                if (side == null) {
                    place.animateTo(currentArea.settled(place.value), motion.defaultSpatial())
                } else {
                    place.animateTo(place.value.copy(x = side), motion.fastSpatial())
                    currentDropped()
                }
            }
        }
        TileSurface(
            description,
            onClick,
            onDropped,
            speaking,
            color,
            Modifier.align(AbsoluteAlignment.TopLeft)
                .absoluteOffset { place.value.round() }
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = ::settle, onDragCancel = ::settle) { change, drag ->
                        change.consume()
                        scope.launch { place.snapTo(place.value + drag) }
                    }
                },
            content,
        )
    }
}

@Composable
private fun TileSurface(
    description: String,
    onClick: () -> Unit,
    onDropped: () -> Unit,
    speaking: Boolean,
    color: Color,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val open = stringResource(Res.string.call_strip_open)
    val hide = stringResource(Res.string.call_tile_hide)
    Surface(
        modifier =
            modifier
                .size(CallTileDefaults.Size)
                .speakingEdge(speaking, MaterialTheme.shapes.extraLarge)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    onClick(open) {
                        onClick()
                        true
                    }
                    customActions =
                        listOf(
                            CustomAccessibilityAction(hide) {
                                onDropped()
                                true
                            },
                        )
                },
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = color,
        contentColor = contentColorFor(color),
        shadowElevation = AppTokens.Elevation.level3,
        border = FloatingBarDefaults.border(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            content = content,
        )
    }
}

internal object CallTileDefaults {
    val Size = DpSize(96.dp, 112.dp)
    val Margin = 12.dp
}

/** Where the tile may stand: between the sides of the app, in pixels. */
internal data class TileArea(val width: Float, val height: Float, val tile: Size, val margin: Float) {

    /** At the side nearest to [place], on the screen with all of its height. */
    fun settled(place: Offset): Offset {
        val right = width - tile.width - margin
        val onTheLeft = place.x + tile.width / 2 < width / 2
        val bottom = (height - tile.height - margin).coerceAtLeast(margin)
        return Offset(if (onTheLeft) margin else right, place.y.coerceIn(margin, bottom))
    }

    /** Where it leaves the screen when it is let go at [place]; null while enough of it is inside. */
    fun thrownTo(place: Offset): Float? =
        when {
            place.x < -OUTSIDE * tile.width -> -tile.width
            place.x > width - (1 - OUTSIDE) * tile.width -> width
            else -> null
        }

    private companion object {
        /** The part of it that has to be over the side. */
        const val OUTSIDE = 0.4f
    }
}
