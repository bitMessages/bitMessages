package com.yet1other.bit.feature.avatar

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.peer.model.Avatar
import dev.zacsweers.metro.Inject

/** The first avatar of a new group: any shape in any colour, as there is no id yet to make one from (ADR-061). */
fun interface RandomAvatar {
    operator fun invoke(): Avatar
}

/** Shuffle in the picker: another picture of the same kind in another colour. */
@Inject
internal class AvatarShuffler(private val randomBytes: RandomBytes) : RandomAvatar {

    override fun invoke(): Avatar = Avatar.Shape(random(Avatar.SHAPES), random(Avatar.COLORS))

    /** For a letter only the colour changes: the letter is the nickname's. */
    fun shuffled(now: Avatar): Avatar {
        val color = another(now.color, Avatar.COLORS)
        return when (now) {
            is Avatar.Shape -> Avatar.Shape(another(now.index, Avatar.SHAPES), color)
            is Avatar.Emoji -> Avatar.Emoji(another(now.index, Avatar.EMOJI), color)
            is Avatar.Letter -> Avatar.Letter(color)
        }
    }

    /** An index of 0..<[count] that is not [now], so every press of Shuffle changes the avatar. */
    private fun another(now: Int, count: Int): Int = (now + 1 + random(count - 1)) % count

    private fun random(count: Int): Int {
        val bytes = randomBytes.next(2)
        return ((bytes[0].toInt() and 0xFF shl 8) or (bytes[1].toInt() and 0xFF)) % count
    }
}
