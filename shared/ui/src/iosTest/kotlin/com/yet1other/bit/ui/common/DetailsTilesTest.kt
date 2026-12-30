package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_search
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DetailsTilesTest {

    private val person = listOf("Написать", "Без звука", "Поиск")
    private val group = listOf("Со звуком", "Поиск", "Добавить")

    /** Each tile has room for its longest word, whatever the size of the text. */
    @Test
    fun noWordIsBroken() {
        for (texts in listOf(person, group)) for (scale in listOf(1f, 1.3f, 1.5f, 1.8f, 1.95f, 2f)) {
            val [tiles, words] = show(texts, scale)
            tiles.forEachIndexed { i, tile ->
                assertTrue(tile.width - 16 >= words[i], "${texts[i]} at $scale: ${tile.width - 16} for ${words[i]}")
            }
        }
    }

    @Test
    fun theyStandSideBySideWithOneSizeWhileTheyFit() {
        val tiles = show(person, 1f).first
        assertEquals(1, tiles.map { it.top }.toSet().size)
        assertEquals(1, tiles.map { it.height }.toSet().size)
        assertEquals(3, show(person, 2f).first.map { it.top }.toSet().size)
    }

    /** Where the tiles are on a phone of 375 dp, and how wide the longest word of each is. */
    private fun show(texts: List<String>, scale: Float): Pair<List<Rect>, List<Int>> {
        var words = emptyList<Int>()
        var tiles = emptyList<Rect>()
        runSkikoComposeUiTest(size = Size(375f, 667f)) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    AppTheme(darkTheme = false) {
                        val measurer = rememberTextMeasurer()
                        val style = MaterialTheme.typography.labelMedium
                        words = texts.map { text ->
                            text.split(' ').maxOf { measurer.measure(it, style, softWrap = false).size.width }
                        }
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            DetailsTiles { texts.forEach { DetailsTile(Res.drawable.ic_search, it, it, {}) } }
                        }
                    }
                }
            }
            tiles = texts.map { onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }
        }
        return tiles to words
    }
}
