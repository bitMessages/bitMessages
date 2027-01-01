package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.ListPlace
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive

/**
 * Takes the reversed list to [place] and says so with [onPlaced], also when a finger stopped it on the way: from there
 * the user decides. The item's top comes to rest a little under the top bar, so that a line of what is before it shows.
 * A place that is far away, or the first one, is there in the first frame that has it; a near one is scrolled to. An
 * item that already is whole on the screen stays where it is. The place where the user left the list is taken as it
 * was, always at once.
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
    val way =
        remember(place) {
            place?.let {
                Snapshot.withoutReadObservation {
                    val way =
                        listState.wayTo(it, reversed, lead, density, reduceMotion) {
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
            if (way != null)
                listState.go(
                    way,
                    with(density) { PlaceGap.roundToPx() },
                    toTop = place.item != null && place.below == null,
                )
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
    place.below?.let {
        return Way(found + lead, offset = with(density) { it.dp.roundToPx() }, near = false)
    }
    val info = shown.firstOrNull { it.key == id }
    if (info != null && isWhole(info)) return null
    val size =
        info?.size
            ?: with(density) { (if (reversed[found] is Item.NewMessages) LineHeight else BubbleHeight).roundToPx() }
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
private val LazyListState.room: Int
    get() = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding

private fun LazyListState.isWhole(info: LazyListItemInfo): Boolean = info.offset >= 0 && info.offset + info.size <= room

/** The list stands at its newest row (under it only [lead] rows), or so little above that it follows a new one. */
internal fun LazyListState.isAtEnd(lead: Int, density: Density): Boolean =
    firstVisibleItemIndex <= lead && firstVisibleItemScrollOffset < with(density) { EndSlack.toPx() }

/**
 * Tells [onShown] the oldest and the newest message or system line on the screen while [enabled], each time one of them
 * changes. A row counts once half of it, or [SeenHeight] of a tall one, is between the bars.
 */
@Composable
internal fun RowsShownEffect(
    listState: LazyListState,
    enabled: Boolean,
    onShown: (oldest: String, newest: String) -> Unit,
) {
    val shown by rememberUpdatedState(onShown)
    val enough = with(LocalDensity.current) { SeenHeight.roundToPx() }
    LaunchedEffect(listState, enabled) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val seen =
                listState.layoutInfo.visibleItemsInfo.filter { info ->
                    val visible = minOf(info.offset + info.size, listState.room) - maxOf(info.offset, 0)
                    (info.contentType == ROW_MESSAGE ||
                        info.contentType == ROW_SYSTEM ||
                        info.contentType == ROW_CALL) && visible > 0 && visible >= minOf(info.size / 2, enough)
                }
            if (seen.isEmpty()) null else seen.maxBy { it.index }.key as String to seen.minBy { it.index }.key as String
        }
            .filterNotNull()
            .collect { (oldest, newest) -> shown(oldest, newest) }
    }
}

/**
 * Tells [onStands] where the list stands while [enabled], each time it moves: the last message on the screen and how
 * much of it is below the edge, in dp, or null at the end of the chat.
 */
@Composable
internal fun ListStandsEffect(
    listState: LazyListState,
    enabled: Boolean,
    lead: Int,
    hasNewer: Boolean,
    onStands: (item: String?, below: Int) -> Unit,
) {
    val density = LocalDensity.current
    val stands by rememberUpdatedState(onStands)
    val rows by rememberUpdatedState(lead)
    val goesOn by rememberUpdatedState(hasNewer)
    LaunchedEffect(listState, enabled, density) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val last =
                listState.layoutInfo.visibleItemsInfo
                    .filter { it.contentType == ROW_MESSAGE && it.offset + it.size > 0 }
                    .minByOrNull { it.index }
            when {
                last == null -> null
                !goesOn && listState.isAtEnd(rows, density) -> null to 0
                else -> last.key as String to with(density) { -last.offset.toDp().value.roundToInt() }
            }
        }
            .filterNotNull()
            .collect { (item, below) -> stands(item, below) }
    }
}

/**
 * The list of a chat that another page covers, or that comes back after a turn of the phone: at the row where it stood,
 * whatever came under it meanwhile. At the end of the chat it stays at the end.
 */
@Composable
internal fun rememberChatListState(reversed: List<Item>, lead: Int, hasNewer: Boolean): LazyListState {
    val density = LocalDensity.current
    val saver =
        listSaver<LazyListState, Any>(
            save = { state ->
                val first =
                    state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == state.firstVisibleItemIndex }?.key
                        as? String
                val key = first?.takeIf { hasNewer || !state.isAtEnd(lead, density) }
                listOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, key.orEmpty())
            },
            restore = { (index, offset, key) ->
                val row = reversed.indexOfFirst { it.id == key }
                LazyListState(if (row < 0) index as Int else row + lead, offset as Int)
            },
        )
    return rememberSaveable(saver = saver) { LazyListState() }
}

/** The content types of the rows. */
internal const val ROW_DAY = 0
internal const val ROW_NEW_MESSAGES = 1
internal const val ROW_SYSTEM = 2
internal const val ROW_MESSAGE = 3
internal const val ROW_TYPING = 4
internal const val ROW_CALL = 5

/**
 * The rows that arrived at the end of the chat while the window reached it: each rises in once, when it is first drawn.
 * That can be later, for a user who was reading further up. The history as the chat opens, and what is loaded at either
 * edge, appears without motion.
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
