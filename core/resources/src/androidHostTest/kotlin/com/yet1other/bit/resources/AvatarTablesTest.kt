package com.yet1other.bit.resources

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the tables of ADR-055 §8. Their indexes travel in ANNOUNCE, so a failure here means that phones would draw
 * different avatars for one person: put the entry back. Only new entries at the end change the lists below.
 */
class AvatarTablesTest {
    @Test
    fun theShapesKeepTheirPlaces() {
        val names =
            listOf(
                "Pebble",
                "Diamond",
                "Peak",
                "Hexagon",
                "Drop",
                "Leaf",
                "Heart",
                "Crescent",
                "Sparkle",
                "Star",
                "Burst",
                "Sun",
                "Asterisk",
                "Hourglass",
                "Pinwheel",
                "Compass",
                "Trefoil",
                "Flower",
                "Bloom",
                "Rosette",
                "Blossom",
                "Ring",
                "Target",
                "Planet",
                "Stripes",
                "Waves",
                "Zigzag",
                "Chevrons",
                "Rainbow",
                "Signal",
                "Equalizer",
                "Bolt",
                "Five",
                "Triad",
                "Halo",
                "Cluster",
                "Checker",
                "Tiles",
                "Pixel heart",
                "Quilt",
                "Smile",
                "Wink",
                "Ghost",
                "Cat",
                "Bot",
                "Sprout",
                "Mountain",
                "Fish",
                "Cloud",
                "Snowflake",
                "Pine",
                "Mushroom",
                "Flame",
                "Cactus",
                "Paw",
                "Feather",
                "Crown",
                "Gem",
                "Key",
                "Anchor",
                "Umbrella",
                "Bell",
                "Mug",
                "Kite",
                "Cube",
                "Spiral",
                "Infinity",
                "Hash",
                "Half",
                "Quarters",
                "Cycle",
                "Links",
                "Owl",
                "Bird",
                "Bunny",
                "Bear",
                "Frog",
                "Fox",
                "Butterfly",
                "Snail",
            )
        assertEquals(80, names.size)
        assertEquals(names, AvatarShapes.all.map { it.name })
    }

    @Test
    fun theEmojiKeepTheirPlaces() {
        val emoji =
            listOf(
                "😀",
                "😎",
                "🤓",
                "🥳",
                "😺",
                "🦊",
                "🐻",
                "🐼",
                "🐨",
                "🐯",
                "🦁",
                "🐸",
                "🐵",
                "🐧",
                "🦉",
                "🐙",
                "🦋",
                "🐝",
                "🐢",
                "🦖",
                "🐳",
                "🐬",
                "🦄",
                "🐲",
                "🌵",
                "🌲",
                "🍀",
                "🌻",
                "🌸",
                "🍄",
                "🌙",
                "⭐",
                "🌈",
                "🔥",
                "❄️",
                "🌊",
                "⛰️",
                "🌋",
                "🍉",
                "🍋",
                "🍒",
                "🥑",
                "🍕",
                "🍩",
                "🧁",
                "☕",
                "🚀",
                "🛸",
                "⚓",
                "🎈",
                "🎧",
                "🎸",
                "🎲",
                "🧩",
                "🔭",
                "💡",
                "🔑",
                "🧭",
                "📡",
                "🛰️",
                "🎯",
                "🪁",
                "👾",
                "🤖",
                "🐶",
                "🐰",
                "🐹",
                "🦔",
                "🦩",
                "🦜",
                "🐞",
                "🦀",
                "🌴",
                "🌷",
                "🍓",
                "🍑",
                "🥨",
                "🎨",
                "🪐",
                "🏕️",
            )
        assertEquals(80, emoji.size)
        assertEquals(emoji, AvatarEmoji.all)
    }

    @Test
    fun theColoursKeepTheirPlaces() {
        // The circle and the glyph on it.
        val colors =
            listOf(
                "ffbac2 41141d",
                "ffbe91 3c1b00",
                "decc79 2a2400",
                "aad8a1 082a09",
                "8cdad2 002926",
                "9ad3f6 002738",
                "c3c8ff 1a2049",
                "edbcf2 35183c",
                "ac465a fff4f4",
                "a25300 fff4ef",
                "6d5e00 fef6de",
                "206c24 f0f9e9",
                "006a64 ebfaf7",
                "007098 eff8ff",
                "5360bc f7f5ff",
                "904d9f fff3fb",
                "dfcfbf 2b2218",
                "d3d7e0 1d242c",
                "3a3e45 ededf4",
                "6b4834 ffede5",
                "ffbcac 41160c",
                "c4d389 1f2700",
                "8ed7e6 00282e",
                "d7c2ff 2a1c45",
                "ac4a32 fff4f2",
                "586b00 f7f8e3",
                "007382 ebf9fc",
                "7656b5 fbf4ff",
            )
        assertEquals(28, colors.size)
        assertEquals(colors, AvatarPalette.colors.map { "${it.container.hex()} ${it.onContainer.hex()}" })
    }

    @Test
    fun aDeepColourIsADarkCircle() {
        val deep = AvatarPalette.colors.indices.filter { AvatarPalette.colors[it].deep }
        assertEquals((8..15).toList() + listOf(18, 19) + (24..27), deep)
    }

    @Test
    fun everyShapeIsDrawnWithinTheGrid() {
        AvatarShapes.all.forEach { shape ->
            assertTrue(shape.paths.size in 1..4, shape.name)
            assertEquals(AvatarInk.Glyph, shape.paths.first().ink, "${shape.name}: a cut needs something below it")
            shape.paths.forEach { path ->
                val nodes = PathParser().parsePathString(path.data).toNodes()
                assertTrue(nodes.first() is PathNode.MoveTo, shape.name)
                assertTrue(nodes.flatMap { it.points() }.all { it in 0f..AvatarShapes.GRID }, shape.name)
            }
        }
    }

    private fun Color.hex() = (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')

    private fun PathNode.points(): List<Float> =
        when (this) {
            is PathNode.MoveTo -> listOf(x, y)
            is PathNode.LineTo -> listOf(x, y)
            is PathNode.QuadTo -> listOf(x1, y1, x2, y2)
            is PathNode.CurveTo -> listOf(x1, y1, x2, y2, x3, y3)
            is PathNode.ArcTo -> listOf(arcStartX, arcStartY)
            PathNode.Close -> emptyList()
            else -> error("$this: the tables use absolute M, L, Q, C, A and Z only")
        }
}
