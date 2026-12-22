package com.yet1other.bit.domain.chat

import kotlin.test.Test
import kotlin.test.assertEquals

/** What each kind can do, as decided (ADR-044): a change here is a change of the product. */
class ChatCapabilitiesTest {

    private fun of(kind: ChatKind): Set<String> = with(kind.capabilities) {
        buildSet {
            if (hasProfile) add("profile")
            if (canReply) add("reply")
            if (canReact) add("react")
            if (canDeleteForEveryone) add("delete for everyone")
            if (hasDeliveryInfo) add("info")
            if (canPin) add("pin")
            if (canMute) add("mute")
            if (canArchive) add("archive")
            if (canDelete) add("delete chat")
        }
    }

    @Test
    fun aPrivateChatCanDoEverything() = assertEquals(
        setOf("profile", "reply", "react", "delete for everyone", "info", "pin", "mute", "archive", "delete chat"),
        of(ChatKind.Private("3F2A")),
    )

    @Test
    fun savedMessagesHasNobodyToTellAndStaysInItsPlace() = assertEquals(setOf("reply", "react"), of(ChatKind.Saved))

    @Test
    fun aGroupHasOnlyItsRowSoFar() = assertEquals(setOf("pin", "mute", "archive", "delete chat"), of(ChatKind.Group))
}
