package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp

/**
 * The one item of a list with nothing in it: [before] (the rows that stay on top), [empty] and [after] under it.
 *
 * [empty] stands in the middle of the screen between the system bars, not of the room the app's own bars leave: that
 * moves when a bar or the search field comes or goes. [above] and [below] are what lies between the system bars and
 * this item: the top row, and the list's end padding with the floating bar and the search field. Where the middle is
 * too low or [before] reaches into it, [empty] takes the nearest free place; what is taller than the list scrolls.
 */
@Composable
internal fun LazyItemScope.EmptyPage(
    above: Dp,
    below: Dp,
    before: @Composable () -> Unit = {},
    after: @Composable () -> Unit = {},
    empty: @Composable () -> Unit,
) {
    Layout(
        contents =
            listOf(
                { Spacer(Modifier.fillParentMaxHeight()) },
                { Column { before() } },
                { Column { empty() } },
                { Column { after() } },
            ),
    ) { (screen, top, middle, bottom), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val room = screen.single().measure(loose).height
        val first = top.single().measure(loose)
        val body = middle.single().measure(loose)
        val last = bottom.single().measure(loose)
        val centred = (room + below.roundToPx() - above.roundToPx() - body.height) / 2
        val y = emptyTop(centred, first.height, body.height, last.height, room)
        val width = constraints.maxWidth
        layout(width, maxOf(room, y + body.height + last.height)) {
            first.placeRelative(0, 0)
            body.placeRelative((width - body.width) / 2, y)
            last.placeRelative(0, y + body.height)
        }
    }
}

/**
 * Where [EmptyPage]'s body starts: [centred], else higher so that all is in the [room], and never over the rows before
 * it.
 */
internal fun emptyTop(centred: Int, before: Int, body: Int, after: Int, room: Int): Int =
    minOf(centred, room - body - after).coerceAtLeast(before)
