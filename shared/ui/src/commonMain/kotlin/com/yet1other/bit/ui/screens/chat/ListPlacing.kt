package com.yet1other.bit.ui.screens.chat

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.ChatComponent.Item
import com.yet1other.bit.feature.chat.ChatComponent.ListPlace
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * Takes the reversed list to [place] and says so with [onPlaced], also when a finger stopped it on the way: from there the user
 * decides. The item's top comes to rest a little under the top bar, so that a line of what is before it shows. A place that is far
 * away, or the first one, is there in the first frame that has it; a near one is scrolled to. An item that already is whole on the
 * screen stays where it is.
 */
@Composable
internal fun ListPlaceEffect(
    listState: LazyListState,
    place: ListPlace?,
    /** Newest first; [lead] rows of the list stand before them. */
    reversed: List<Item>,
    lead: Int,
    barPadding: PaddingValues,
    reduceMotion: Boolean,
    onPlaced: (move: Int) -> Unit,
) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current
    val placed by rememberUpdatedState(onPlaced)
    val way = remember(place) {
        place?.let {
            Snapshot.withoutReadObservation {
                val way = listState.wayTo(it, reversed, lead, density, reduceMotion) {
                    val bars = barPadding.calculateTopPadding() + barPadding.calculateBottomPadding()
                    window.containerSize.height - with(density) { bars.roundToPx() }
                }
                if (way != null && !way.near) listState.requestScrollToItem(way.index, way.offset)
                way
            }
        }
    }
    LaunchedEffect(place) {
        if (place == null) return@LaunchedEffect
        try {
            if (way != null) listState.go(way, with(density) { PlaceGap.roundToPx() }, toTop = place.item != null)
        } finally {
            // Not when another place came or the chat left the screen: the list is not there yet.
            if (isActive) placed(place.move)
        }
    }
}

/** [near]: scrolled to. [offset]: as in `scrollToItem`; a guess while the item has no size yet. */
private class Way(val index: Int, val offset: Int, val near: Boolean)

/** Null when there is nothing to do: the item is whole on the screen, or not in the list any more. */
private fun LazyListState.wayTo(
    place: ListPlace,
    reversed: List<Item>,
    lead: Int,
    density: Density,
    reduceMotion: Boolean,
    room: () -> Int,
): Way? {
    val shown = layoutInfo.visibleItemsInfo
    val from = shown.firstNotNullOfOrNull { info -> reversed.indexOfFirst { it.id == info.key }.takeIf { it >= 0 } }
    fun near(to: Int) = !reduceMotion && from != null && abs(from - to) <= NEAR_ROWS
    val id = place.item ?: return Way(index = 0, offset = 0, near = near(0))
    val found = reversed.indexOfFirst { it.id == id }
    if (found < 0) return null
    val info = shown.firstOrNull { it.key == id }
    if (info != null && isWhole(info)) return null
    val size = info?.size ?: with(density) { (if (reversed[found] is Item.NewMessages) LineHeight else BubbleHeight).roundToPx() }
    val height = if (shown.isEmpty()) room() else this.room
    return Way(found + lead, offset = size - (height - with(density) { PlaceGap.roundToPx() }), near(found))
}

private suspend fun LazyListState.go(way: Way, gap: Int, toTop: Boolean) {
    if (way.near) animateScrollToItem(way.index, way.offset) else scrollToItem(way.index, way.offset)
    if (!toTop) return
    // Now the item has its size.
    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == way.index } ?: return
    val offset = info.size - (room - gap)
    if (way.near) animateScrollBy((offset + info.offset).toFloat()) else scrollToItem(way.index, offset)
}

/** The height between the bars. In the reversed list offsets count from its bottom, up. */
private val LazyListState.room: Int get() = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding

private fun LazyListState.isWhole(info: LazyListItemInfo): Boolean = info.offset >= 0 && info.offset + info.size <= room

/** The list stands at its newest row (under it only [lead] rows), or so little above that it follows a new one. */
internal fun LazyListState.isAtEnd(lead: Int, density: Density): Boolean =
    firstVisibleItemIndex <= lead && firstVisibleItemScrollOffset < with(density) { EndSlack.toPx() }

/**
 * Tells [onShown] the oldest and the newest message or system line on the screen while [enabled], each time one of them changes. A
 * row counts once half of it, or [SeenHeight] of a tall one, is between the bars.
 */
@Composable
internal fun RowsShownEffect(listState: LazyListState, enabled: Boolean, onShown: (oldest: String, newest: String) -> Unit) {
    val shown by rememberUpdatedState(onShown)
    val enough = with(LocalDensity.current) { SeenHeight.roundToPx() }
    LaunchedEffect(listState, enabled) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val seen = listState.layoutInfo.visibleItemsInfo.filter { info ->
                val visible = minOf(info.offset + info.size, listState.room) - maxOf(info.offset, 0)
                (info.contentType == ROW_MESSAGE || info.contentType == ROW_SYSTEM) && visible > 0 && visible >= minOf(info.size / 2, enough)
            }
            if (seen.isEmpty()) null else seen.maxBy { it.index }.key as String to seen.minBy { it.index }.key as String
        }.filterNotNull().collect { (oldest, newest) -> shown(oldest, newest) }
    }
}

/** The content types of the rows. */
internal const val ROW_DAY = 0
internal const val ROW_NEW_MESSAGES = 1
internal const val ROW_SYSTEM = 2
internal const val ROW_MESSAGE = 3
internal const val ROW_TYPING = 4

/**
 * The rows that arrived at the end of the chat while the window reached it: each rises in once, when it is first drawn. That can be
 * later, for a user who was reading further up. The history as the chat opens, and what is loaded at either edge, appears without
 * motion.
 */
internal class ArrivedRows {
    private var last: String? = null
    private val waiting = HashSet<String>()

    /** True when [items] go on after what was the end of the chat. [hasNewer]: they do not reach the end now. */
    fun follow(items: List<Item>, hasNewer: Boolean): Boolean {
        val end = last
        last = items.lastOrNull()?.id.takeIf { !hasNewer }
        if (end == null || hasNewer || end == last) return false
        val from = items.indexOfLast { it.id == end }
        if (from < 0) return false
        for (index in from + 1..items.lastIndex) waiting += items[index].id
        return true
    }

    fun rises(id: String): Boolean = id in waiting

    fun markShown(id: String) {
        waiting -= id
    }
}

/** So many rows away, the list scrolls to a place; further, it jumps. */
private const val NEAR_ROWS = 30
private val PlaceGap = 56.dp
private val LineHeight = 44.dp
private val BubbleHeight = 64.dp
private val SeenHeight = 32.dp
private val EndSlack = 64.dp
