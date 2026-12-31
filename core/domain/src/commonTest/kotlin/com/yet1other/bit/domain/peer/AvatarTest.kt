package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.AvatarSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AvatarTest {
    @Test
    fun theExamplesOfTheAdr() {
        assertEquals(Avatar.Shape(12, 3), AvatarSeed(0x000C03).avatarOrNull("Ruslan"))
        assertEquals(Avatar.Emoji(5, 1), AvatarSeed(0x100501).avatarOrNull("Ruslan"))
        assertEquals(Avatar.Letter(18), AvatarSeed(0x200012).avatarOrNull("Ruslan"))
    }

    @Test
    fun everyAvatarSurvivesItsSeed() {
        for (color in 0..<Avatar.COLORS) {
            val all =
                List(Avatar.SHAPES) { Avatar.Shape(it, color) } +
                    List(Avatar.EMOJI) { Avatar.Emoji(it, color) } +
                    Avatar.Letter(color)
            for (avatar in all) assertEquals(avatar, AvatarSeed.of(avatar).avatarOrNull("A"))
        }
    }

    @Test
    fun whatThisVersionDoesNotKnowIsTheDefault() {
        // A later version, the reserved kind, an index and a color past the end.
        for (bits in listOf(0x400C03, 0xC00C03, 0x300000, 0x005003, 0x105001, 0x000C1C, 0xFFFFFF)) {
            assertNull(AvatarSeed(bits).avatarOrNull("Ruslan"), bits.toString(16))
        }
    }

    @Test
    fun aLetterNeedsANickname() {
        assertNull(AvatarSeed(0x200012).avatarOrNull(null))
        assertNull(AvatarSeed(0x200012).avatarOrNull(" "))
    }

    @Test
    fun theReservedBitsAndTheIndexOfALetterAreIgnored() {
        assertEquals(Avatar.Shape(12, 3), AvatarSeed(0x0F0C03).avatarOrNull(null))
        assertEquals(Avatar.Letter(18), AvatarSeed(0x20FF12).avatarOrNull("Ruslan"))
    }

    @Test
    fun aSeedIsThreeBytes() {
        assertFailsWith<IllegalArgumentException> { AvatarSeed(0x1000000) }
        assertFailsWith<IllegalArgumentException> { AvatarSeed(-1) }
        assertFailsWith<IllegalArgumentException> { AvatarSeed.of(Avatar.Shape(80, 0)) }
    }
}
