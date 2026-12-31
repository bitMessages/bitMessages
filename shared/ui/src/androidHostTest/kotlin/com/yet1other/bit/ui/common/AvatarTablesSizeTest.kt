package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.resources.AvatarEmoji
import com.yet1other.bit.resources.AvatarPalette
import com.yet1other.bit.resources.AvatarShapes
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * core:domain says which indexes this build draws and core:resources holds the tables: an index without an entry would
 * crash.
 */
class AvatarTablesSizeTest {
    @Test
    fun everyIndexTheDomainAcceptsHasAnEntry() {
        assertEquals(Avatar.SHAPES, AvatarShapes.all.size)
        assertEquals(Avatar.EMOJI, AvatarEmoji.all.size)
        assertEquals(Avatar.COLORS, AvatarPalette.colors.size)
    }
}
