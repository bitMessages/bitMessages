package com.yet1other.bit.domain.peer

import kotlin.jvm.JvmInline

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

/**
 * The 3 bytes an ANNOUNCE carries (ADR-055 §3): version and kind, index, color. Kept as received, also when this build
 * cannot draw them: a later one may.
 */
@JvmInline
value class AvatarSeed(val bits: Int) {
    init {
        require(bits in 0..0xFF_FFFF) { "an avatar seed is 3 bytes" }
    }

    /**
     * What to draw, or null when it is the default of the peer's key: an unknown version, kind, index or color, or a
     * letter without a [nickname].
     */
    fun avatarOrNull(nickname: String?): Avatar? {
        val head = bits ushr 16
        val index = (bits ushr 8) and 0xFF
        val color = bits and 0xFF
        if (head ushr 6 != VERSION || color >= Avatar.COLORS) return null
        return when ((head ushr 4) and 0x3) {
            SHAPE -> if (index < Avatar.SHAPES) Avatar.Shape(index, color) else null
            EMOJI -> if (index < Avatar.EMOJI) Avatar.Emoji(index, color) else null
            LETTER -> if (nickname.isNullOrBlank()) null else Avatar.Letter(color)
            else -> null
        }
    }

    companion object {
        private const val VERSION = 0
        private const val SHAPE = 0
        private const val EMOJI = 1
        private const val LETTER = 2

        fun of(avatar: Avatar): AvatarSeed =
            when (avatar) {
                is Avatar.Shape -> seed(SHAPE, avatar.index, Avatar.SHAPES, avatar.color)
                is Avatar.Emoji -> seed(EMOJI, avatar.index, Avatar.EMOJI, avatar.color)
                is Avatar.Letter -> seed(LETTER, index = 0, count = 1, avatar.color)
            }

        private fun seed(kind: Int, index: Int, count: Int, color: Int): AvatarSeed {
            require(index in 0..<count && color in 0..<Avatar.COLORS) { "not an avatar of this version" }
            return AvatarSeed((kind shl 20) or (index shl 8) or color)
        }
    }
}
