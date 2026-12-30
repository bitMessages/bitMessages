package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** One identity hue: avatar container and the initial on it. */
@Immutable data class IdentityColor(val container: Color, val onContainer: Color)

/**
 * The identity palette from theme/identity.css: 8 hues 45 degrees apart, light T80/T10, dark T30/T90. Index = first
 * byte of the identity key fingerprint mod 8, so a peer has the same colour on every phone.
 */
object IdentityColors {
    /** Number of hues; [of] wraps any index into it. */
    const val Count = 8

    private val light =
        listOf(
            IdentityColor(Color(0xFFFFB2BC), Color(0xFF3B0714)),
            IdentityColor(Color(0xFFFFB783), Color(0xFF301400)),
            IdentityColor(Color(0xFFD9C76F), Color(0xFF211B00)),
            IdentityColor(Color(0xFFA2D399), Color(0xFF002203)),
            IdentityColor(Color(0xFF81D5CD), Color(0xFF00201E)),
            IdentityColor(Color(0xFF90CEF4), Color(0xFF001E2C)),
            IdentityColor(Color(0xFFBCC3FF), Color(0xFF0D154B)),
            IdentityColor(Color(0xFFE9B5EF), Color(0xFF300A39)),
        )

    private val dark =
        listOf(
            IdentityColor(Color(0xFF72333E), Color(0xFFFFD9DD)),
            IdentityColor(Color(0xFF6D390B), Color(0xFFFFDCC5)),
            IdentityColor(Color(0xFF524700), Color(0xFFF6E388)),
            IdentityColor(Color(0xFF255023), Color(0xFFBDF0B3)),
            IdentityColor(Color(0xFF00504B), Color(0xFF9DF2E9)),
            IdentityColor(Color(0xFF004C69), Color(0xFFC4E7FF)),
            IdentityColor(Color(0xFF3B4279), Color(0xFFDFE0FF)),
            IdentityColor(Color(0xFF603768), Color(0xFFFDD6FF)),
        )

    fun of(index: Int, dark: Boolean): IdentityColor = (if (dark) this.dark else light)[index.mod(Count)]
}
