package com.yet1other.bit.media

/** Pixels as 0xAARRGGBB, row by row. */
class Pixels(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "$width x $height is not ${argb.size}" }
    }
}
