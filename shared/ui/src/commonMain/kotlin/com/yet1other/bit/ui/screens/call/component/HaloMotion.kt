package com.yet1other.bit.ui.screens.call.component

/** What the outer ring around the avatar does. */
internal enum class HaloMotion {
    Still,
    /** It spreads again and again while a phone rings. */
    Ringing,
    /** It follows the voice. */
    Talking,
}
