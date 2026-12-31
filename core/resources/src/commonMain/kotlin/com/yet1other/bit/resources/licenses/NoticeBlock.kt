package com.yet1other.bit.resources.licenses

/**
 * One block of a library's full notice, in reading order. The license page lays out one block at a time (a long license
 * is many blocks), so it never measures a whole license text at once.
 */
sealed interface NoticeBlock {
    /** The name of a license or NOTICE file. */
    data class Heading(val text: String) : NoticeBlock

    data class Line(val text: String, val style: LineStyle) : NoticeBlock
}
