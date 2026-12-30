package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.PathParser

/**
 * One path of a shape: SVG path [data] in a square of [AvatarShapes.GRID] units. Filled when [strokeWidth] is null,
 * else a line of that width in the same units with round caps and joins.
 */
@Immutable
class AvatarPath
internal constructor(
    val data: String,
    val strokeWidth: Float?,
    val ink: AvatarInk,
    private val evenOdd: Boolean,
) {
    /** Parsed once per process, on the first draw, and never changed after. */
    val path: Path by lazy {
        PathParser().parsePathString(data).toPath().apply {
            fillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
        }
    }
}
