package com.yet1other.bit.resources

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the tables of ADR-055 §8. Their indexes travel in ANNOUNCE, so a failure here means that phones would draw
 * different avatars for one person: put the entry back. Only new entries at the end change the lists below.
 */
class AvatarTablesTest {
    @Test
    fun theColoursKeepTheirPlaces() {
        // The circle and the glyph on it.
        val colors = listOf(
            "ffbac2 41141d", "ffbe91 3c1b00", "decc79 2a2400", "aad8a1 082a09",
            "8cdad2 002926", "9ad3f6 002738", "c3c8ff 1a2049", "edbcf2 35183c",
            "ac465a fff4f4", "a25300 fff4ef", "6d5e00 fef6de", "206c24 f0f9e9",
            "006a64 ebfaf7", "007098 eff8ff", "5360bc f7f5ff", "904d9f fff3fb",
            "dfcfbf 2b2218", "d3d7e0 1d242c", "3a3e45 ededf4", "6b4834 ffede5",
            "ffbcac 41160c", "c4d389 1f2700", "8ed7e6 00282e", "d7c2ff 2a1c45",
            "ac4a32 fff4f2", "586b00 f7f8e3", "007382 ebf9fc", "7656b5 fbf4ff",
        )
        assertEquals(28, colors.size)
        assertEquals(colors, AvatarPalette.colors.map { "${it.container.hex()} ${it.onContainer.hex()}" })
    }

    @Test
    fun aDeepColourIsADarkCircle() {
        val deep = AvatarPalette.colors.indices.filter { AvatarPalette.colors[it].deep }
        assertEquals((8..15).toList() + listOf(18, 19) + (24..27), deep)
    }

    private fun Color.hex() = (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')
}
