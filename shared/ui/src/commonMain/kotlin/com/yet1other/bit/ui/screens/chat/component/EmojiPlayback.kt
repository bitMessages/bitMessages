package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import com.yet1other.bit.ui.common.rememberAppMotion

/**
 * Which [emoji] of one big-emoji message play their animation now. One that has an animation ([hasAnimation]) can be
 * played, one time per tap; a tap while it plays changes nothing. A single emoji also plays once when the message
 * appears. Under reduce motion nothing can be played.
 */
@Stable
internal class EmojiPlayback(
    val emoji: List<String>,
    private val reduceMotion: Boolean,
    private val hasAnimation: (String) -> Boolean = NotoEmoji::has,
) {
    private val playing = mutableStateListOf<Boolean>().apply { repeat(emoji.size) { add(false) } }
    private val places = arrayOfNulls<LayoutCoordinates>(emoji.size)

    init {
        if (emoji.size == 1) play(0)
    }

    fun canPlay(index: Int): Boolean = !reduceMotion && hasAnimation(emoji[index])

    fun isPlaying(index: Int): Boolean = playing[index]

    /** Starts one play of the emoji at [index], unless it can't be played or already plays. */
    fun play(index: Int) {
        if (canPlay(index)) playing[index] = true
    }

    /** The one play ended (or its file could not be read): back to the still emoji. */
    fun onFinished(index: Int) {
        playing[index] = false
    }

    /**
     * A touch on the emoji at [index], or beside all of them (null: on the time). Returns true when the touch is the
     * message's, which opens its menu; a touch on an emoji never is, also when that emoji has no animation.
     */
    fun onTap(index: Int?): Boolean {
        if (index == null) return true
        play(index)
        return false
    }

    /** Indices to offer screen readers: each different emoji that can be played, once. */
    fun playableOnce(): List<Int> = emoji.indices.filter { canPlay(it) && emoji.indexOf(emoji[it]) == it }

    fun onPlaced(index: Int, coordinates: LayoutCoordinates) {
        places[index] = coordinates
    }

    /** The emoji under [tap], a point in [message]'s coordinates. */
    fun indexAt(message: LayoutCoordinates?, tap: Offset): Int? {
        if (message == null || !message.isAttached) return null
        return indexAt(
            places.map { place -> place?.takeIf { it.isAttached }?.let { message.localBoundingBoxOf(it) } },
            tap,
        )
    }
}

internal fun indexAt(bounds: List<Rect?>, tap: Offset): Int? =
    bounds.indexOfFirst { it != null && tap in it }.takeIf { it >= 0 }

/** The playback of a message's big [emoji]; null when it has none. Kept while the row is in the list. */
@Composable
internal fun rememberEmojiPlayback(emoji: List<String>): EmojiPlayback? {
    val reduceMotion = rememberAppMotion().reduceMotion
    return remember(emoji, reduceMotion) { if (emoji.isEmpty()) null else EmojiPlayback(emoji, reduceMotion) }
}
