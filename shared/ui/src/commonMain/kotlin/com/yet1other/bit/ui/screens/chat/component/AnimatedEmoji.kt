package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import com.yet1other.bit.resources.Res
import io.github.alexzhirkevich.compottie.LottieCompositionSpec
import io.github.alexzhirkevich.compottie.rememberLottieAnimatable
import io.github.alexzhirkevich.compottie.rememberLottieComposition
import io.github.alexzhirkevich.compottie.rememberLottiePainter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [still], the emoji as text, and over it, while [playing], one play of [emoji]'s Noto animation
 * (`core/resources/.../files/emoji/noto`, CC BY 4.0, see its NOTICE.md). The box is always the still emoji's, so the
 * row keeps its height. The file is read and parsed off the main thread when a play starts; until it can be drawn, and
 * after the play, the still emoji shows. [onFinished] ends the play.
 */
@Composable
internal fun AnimatedEmoji(
    emoji: String,
    playing: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    still: @Composable () -> Unit,
) {
    var covered by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(Modifier.graphicsLayer { alpha = if (covered) 0f else 1f }) { still() }
        if (playing)
            OnePlay(emoji, onCover = { covered = it }, onFinished = onFinished, modifier = Modifier.matchParentSize())
    }
}

@Composable
private fun OnePlay(emoji: String, onCover: (Boolean) -> Unit, onFinished: () -> Unit, modifier: Modifier) {
    val result =
        rememberLottieComposition(emoji) {
            LottieCompositionSpec.JsonString(
                withContext(Dispatchers.Default) { NotoEmoji.read(emoji) } ?: error("No Noto animation for $emoji"),
            )
        }
    val animatable = rememberLottieAnimatable()
    val painter = rememberLottiePainter(result.value, progress = { animatable.progress })
    val currentPainter by rememberUpdatedState(painter)
    LaunchedEffect(Unit) {
        try {
            val composition = result.await()
            // The painter is built off the main thread too; it has a size once it can draw.
            val ready =
                withTimeoutOrNull(PAINTER_TIMEOUT_MILLIS) {
                    snapshotFlow { currentPainter.intrinsicSize.isSpecified }.first { it }
                }
            if (ready == true) {
                onCover(true)
                animatable.animate(composition, iterations = 1)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A file that can't be read or parsed: the emoji stays still.
        }
        onFinished()
    }
    DisposableEffect(Unit) { onDispose { onCover(false) } }
    Image(painter = painter, contentDescription = null, modifier = modifier)
}

private const val PAINTER_TIMEOUT_MILLIS = 3_000L

/** The bundled Noto animations, one Lottie JSON file per emoji, named by its code points as Google names them. */
internal object NotoEmoji {
    private const val DIR = "files/emoji/noto"

    /** The file names, without ".json"; a test compares them with the folder. */
    val NAMES: Set<String> =
        ("1f308 1f31f 1f338 1f339 1f340 1f355 1f381 1f382 1f383 1f388 1f389 1f38a 1f3b6 1f431 1f440 1f447 " +
                "1f448 1f449 1f44b 1f44c 1f44d 1f44e 1f44f 1f451 1f47b 1f480 1f48b 1f490 1f493 1f494 1f495 1f496 " +
                "1f497 1f499 1f49a 1f49c 1f49e 1f4a5 1f4a9 1f4aa 1f4ab 1f4af 1f525 1f5a4 1f600 1f601 1f602 1f603 " +
                "1f604 1f605 1f606 1f607 1f608 1f609 1f60a 1f60b 1f60c 1f60d 1f60e 1f60f 1f610 1f611 1f612 1f614 " +
                "1f618 1f61a 1f61c 1f61e 1f621 1f622 1f624 1f629 1f62c 1f62d 1f62e 1f62f 1f631 1f633 1f634 1f635 " +
                "1f637 1f642 1f643 1f644 1f648 1f64c 1f64f 1f680 1f911 1f912 1f913 1f914 1f916 1f917 1f91d 1f91e " +
                "1f923 1f924 1f929 1f92a 1f92c 1f92d 1f92f 1f970 1f972 1f973 1f974 1f975 1f976 1f979 1f97a 1f984 " +
                "1f9d0 1fae0 1fae1 1faf6 2615 263a_fe0f 26a1 2705 270c_fe0f 2728 2764_fe0f 2b50")
            .split(' ')
            .toSet()

    /** Whether the app bundles an animation for [emoji]. */
    fun has(emoji: String): Boolean = nameOf(emoji) != null

    suspend fun read(emoji: String): String? = nameOf(emoji)?.let { Res.readBytes("$DIR/$it.json").decodeToString() }

    /** The exact code points first, then without the emoji variation selector. */
    private fun nameOf(emoji: String): String? = fileNames(emoji).firstOrNull { it in NAMES }

    /** "2764_fe0f" then "2764" for ❤️: lowercase hex code points joined by "_", as on fonts.gstatic.com. */
    fun fileNames(emoji: String): List<String> {
        val points = codePoints(emoji)
        if (points.isEmpty()) return emptyList()
        val exact = points.joinToString("_") { it.toString(16) }
        val bare = points.filter { it != VS16 }.joinToString("_") { it.toString(16) }
        return if (bare == exact || bare.isEmpty()) listOf(exact) else listOf(exact, bare)
    }

    private fun codePoints(text: String): List<Int> {
        val points = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val high = text[i]
            if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                points += 0x10000 + ((high.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i += 2
            } else {
                points += high.code
                i += 1
            }
        }
        return points
    }

    private const val VS16 = 0xFE0F
}
