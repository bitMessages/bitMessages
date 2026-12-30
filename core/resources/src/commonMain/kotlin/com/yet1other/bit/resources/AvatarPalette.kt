package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** One avatar colour: the circle and what is drawn on it. [deep]: a dark circle with a light glyph. */
@Immutable data class AvatarColor(val container: Color, val onContainer: Color, val deep: Boolean)

/**
 * The circles of the generated avatars (ADR-055 §8), the same in the light and the dark theme. The index travels in
 * ANNOUNCE, so this table is part of the protocol: a colour never moves, goes or turns into another one, and new ones
 * come at the end. The text of names keeps [IdentityColors]. 0-7 are the soft colours of its eight hues and 8-15 the
 * deep ones, so the default avatar of a key has the hue of the name.
 */
object AvatarPalette {
    val colors: List<AvatarColor> =
        listOf(
            soft(Color(0xFFFFBAC2), Color(0xFF41141D)), // 0 Rose
            soft(Color(0xFFFFBE91), Color(0xFF3C1B00)), // 1 Apricot
            soft(Color(0xFFDECC79), Color(0xFF2A2400)), // 2 Mustard
            soft(Color(0xFFAAD8A1), Color(0xFF082A09)), // 3 Moss
            soft(Color(0xFF8CDAD2), Color(0xFF002926)), // 4 Teal
            soft(Color(0xFF9AD3F6), Color(0xFF002738)), // 5 Sky
            soft(Color(0xFFC3C8FF), Color(0xFF1A2049)), // 6 Iris
            soft(Color(0xFFEDBCF2), Color(0xFF35183C)), // 7 Orchid
            deep(Color(0xFFAC465A), Color(0xFFFFF4F4)), // 8 Rose
            deep(Color(0xFFA25300), Color(0xFFFFF4EF)), // 9 Apricot
            deep(Color(0xFF6D5E00), Color(0xFFFEF6DE)), // 10 Mustard
            deep(Color(0xFF206C24), Color(0xFFF0F9E9)), // 11 Moss
            deep(Color(0xFF006A64), Color(0xFFEBFAF7)), // 12 Teal
            deep(Color(0xFF007098), Color(0xFFEFF8FF)), // 13 Sky
            deep(Color(0xFF5360BC), Color(0xFFF7F5FF)), // 14 Iris
            deep(Color(0xFF904D9F), Color(0xFFFFF3FB)), // 15 Orchid
            soft(Color(0xFFDFCFBF), Color(0xFF2B2218)), // 16 Stone
            soft(Color(0xFFD3D7E0), Color(0xFF1D242C)), // 17 Mist
            deep(Color(0xFF3A3E45), Color(0xFFEDEDF4)), // 18 Graphite
            deep(Color(0xFF6B4834), Color(0xFFFFEDE5)), // 19 Umber
            soft(Color(0xFFFFBCAC), Color(0xFF41160C)), // 20 Coral
            soft(Color(0xFFC4D389), Color(0xFF1F2700)), // 21 Lime
            soft(Color(0xFF8ED7E6), Color(0xFF00282E)), // 22 Ocean
            soft(Color(0xFFD7C2FF), Color(0xFF2A1C45)), // 23 Violet
            deep(Color(0xFFAC4A32), Color(0xFFFFF4F2)), // 24 Coral
            deep(Color(0xFF586B00), Color(0xFFF7F8E3)), // 25 Lime
            deep(Color(0xFF007382), Color(0xFFEBF9FC)), // 26 Ocean
            deep(Color(0xFF7656B5), Color(0xFFFBF4FF)), // 27 Violet
        )

    private fun soft(container: Color, onContainer: Color) = AvatarColor(container, onContainer, deep = false)

    private fun deep(container: Color, onContainer: Color) = AvatarColor(container, onContainer, deep = true)
}
