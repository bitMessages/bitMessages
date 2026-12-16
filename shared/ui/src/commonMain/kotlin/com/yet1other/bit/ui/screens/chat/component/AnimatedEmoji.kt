package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.rememberAppMotion
import io.github.alexzhirkevich.compottie.LottieCompositionSpec
import io.github.alexzhirkevich.compottie.animateLottieCompositionAsState
import io.github.alexzhirkevich.compottie.rememberLottieComposition
import io.github.alexzhirkevich.compottie.rememberLottiePainter

/**
 * Plays [emoji]'s Noto animation once, as a square the size of a [size] glyph, when the app bundles one
 * (`core/resources/.../files/emoji/noto`, CC BY 4.0, see its NOTICE.md) and reduce motion is off. Until the
 * animation is ready, when there is none, or under reduce motion, it shows [still] instead: the emoji as text.
 * The last frame stays after the one play; scrolling the message back into view plays it again.
 */
@Composable
internal fun AnimatedEmoji(emoji: String, size: TextUnit, modifier: Modifier = Modifier, still: @Composable () -> Unit) {
    if (rememberAppMotion().reduceMotion) {
        Box(modifier) { still() }
        return
    }
    val result = rememberLottieComposition(emoji) {
        LottieCompositionSpec.JsonString(NotoEmoji.read(emoji) ?: error("No Noto animation for $emoji"))
    }
    val composition = result.value
    if (composition == null) {
        Box(modifier) { still() }
        return
    }
    val progress = animateLottieCompositionAsState(composition, iterations = 1)
    val side = with(LocalDensity.current) { size.toDp() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = rememberLottiePainter(composition, progress = { progress.value }),
            contentDescription = null,
            modifier = Modifier.size(side),
        )
    }
}

/** The bundled Noto animations, one Lottie JSON file per emoji, named by its code points as Google names them. */
internal object NotoEmoji {
    private const val DIR = "files/emoji/noto"

    /** The JSON for [emoji], trying its exact code points first and then without the emoji variation selector. */
    suspend fun read(emoji: String): String? =
        fileNames(emoji).firstNotNullOfOrNull { name ->
            runCatching { Res.readBytes("$DIR/$name.json").decodeToString() }.getOrNull()
        }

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
