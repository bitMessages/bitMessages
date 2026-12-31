package com.yet1other.bit.domain.settings.model

/**
 * C20 Colour: the Material 3 palettes, in the order of the picker. [BitMessages], a vivid green, is the app's own and
 * the default (Ruslan, 2026-12-24); before it [Purple] was. Stored by name: a phone that chose one keeps it, one that
 * never chose gets the default.
 */
enum class ColorPalette {
    BitMessages,
    Purple,
    Blue,
    Teal,
    Green,
    Amber,
    Red,
    Pink,
    Grey,
}
