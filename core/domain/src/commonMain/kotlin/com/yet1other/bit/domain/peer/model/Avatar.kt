package com.yet1other.bit.domain.peer.model

/** An avatar every build of this version can draw (ADR-055 §3). The index tables are part of the protocol. */
sealed interface Avatar {
    /** 0..<[COLORS], an index into the avatar palette. */
    val color: Int

    data class Shape(val index: Int, override val color: Int) : Avatar

    data class Emoji(val index: Int, override val color: Int) : Avatar

    /** The first letter of the nickname. Only for a peer that has one. */
    data class Letter(override val color: Int) : Avatar

    companion object {
        const val SHAPES = 80
        const val EMOJI = 80
        const val COLORS = 28
    }
}
