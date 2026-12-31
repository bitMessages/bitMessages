package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatKind
import kotlin.test.Test
import kotlin.test.assertEquals

/** What each kind can do, as decided (ADR-044): a change here is a change of the product. */
class ChatCapabilitiesTest {

    private fun of(kind: ChatKind): Set<String> =
        with(kind.capabilities) {
            buildSet {
                if (hasProfile) add("profile")
                if (showsAuthors) add("authors")
                if (hasGreeting) add("greeting")
                if (canReply) add("reply")
                if (canReact) add("react $reactionsPerPerson")
                if (canDeleteForEveryone) add("delete for everyone")
                if (canEdit) add("edit")
                if (hasDeliveryInfo) add("info")
                if (acceptsForwards) add("forward into")
                if (canSelect) add("select")
                if (canForward) add("forward")
                if (canSearch) add("search")
                if (canDeleteMessages) add("delete messages")
                if (canAttach) add("attach")
                if (sendsVoice) add("voice")
                if (showsTyping) add("typing")
                if (canPin) add("pin")
                if (canMute) add("mute")
                if (canArchive) add("archive")
                if (canDelete) add("delete chat")
            }
        }

    @Test
    fun aPrivateChatCanDoEverything() =
        assertEquals(
            setOf(
                "profile",
                "greeting",
                "reply",
                "react 8",
                "delete for everyone",
                "edit",
                "info",
                "forward into",
                "select",
                "forward",
                "search",
                "delete messages",
                "attach",
                "voice",
                "typing",
                "pin",
                "mute",
                "archive",
                "delete chat",
            ),
            of(ChatKind.Private("3F2A")),
        )

    @Test
    fun savedMessagesHasNobodyToTellAndStaysInItsPlace() =
        assertEquals(
            setOf(
                "reply",
                "react 8",
                "edit",
                "forward into",
                "select",
                "forward",
                "search",
                "delete messages",
                "attach",
                "voice",
            ),
            of(ChatKind.Saved),
        )

    /** ADR-061: texts and replies first. A chat of a group goes by leaving it. */
    @Test
    fun aGroupHasTextsAndReplies() =
        assertEquals(
            setOf(
                "authors",
                "reply",
                "info",
                "forward into",
                "select",
                "forward",
                "search",
                "delete messages",
                "pin",
                "mute",
                "archive",
            ),
            of(ChatKind.Group),
        )

    /** ADR-044 §12: a feature that is new on the chat screen stays off here until an ADR opens it. */
    @Test fun theLiveAreaIsPublicAndOpensNothingElse() = assertEquals(setOf("authors", "reply"), of(ChatKind.Live))

    @Test
    fun theLimitOfATextIsTheOneOfItsPacket() {
        assertEquals(4_096, ChatKind.Private("3F2A").capabilities.maxTextBytes)
        assertEquals(4_096, ChatKind.Saved.capabilities.maxTextBytes)
        assertEquals(500, ChatKind.Live.capabilities.maxTextBytes)
    }

    /** Every flag of the class is in [of]: a new one fails here until each kind's list above is looked at. */
    @Test
    fun noFlagIsForgotten() {
        val all = ChatKind.Live.capabilities.toString().substringAfter('(').split(", ").map { it.substringBefore('=') }
        assertEquals(FLAGS, all)
    }

    private companion object {
        val FLAGS =
            listOf(
                "hasProfile",
                "showsAuthors",
                "hasGreeting",
                "canReply",
                "reactionsPerPerson",
                "canDeleteForEveryone",
                "canEdit",
                "hasDeliveryInfo",
                "maxTextBytes",
                "acceptsForwards",
                "canSelect",
                "canForward",
                "canSearch",
                "canDeleteMessages",
                "canAttach",
                "showsTyping",
                "canPin",
                "canMute",
                "canArchive",
                "canDelete",
                "sendsVoice",
            )
    }
}
