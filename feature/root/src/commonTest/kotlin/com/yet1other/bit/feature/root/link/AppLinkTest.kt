package com.yet1other.bit.feature.root.link

import com.yet1other.bit.domain.chat.model.ChatId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLinkTest {

    @Test
    fun aChatLinkIsReadBackAsItWasWritten() {
        val link = AppLink.Chat(ChatId(42))
        assertEquals("bitmessage://chat/42", link.url)
        assertEquals(link, AppLink.parse(link.url))
        assertEquals(AppLink.Chat(ChatId(Long.MAX_VALUE)), AppLink.parse("bitmessage://chat/${Long.MAX_VALUE}"))
    }

    @Test
    fun anythingElseIsNoLink() {
        val others =
            listOf(
                "",
                "bitmessage://chat",
                "bitmessage://chat/",
                "bitmessage://chat/0",
                "bitmessage://chat/-1",
                "bitmessage://chat/+1",
                "bitmessage://chat/1/profile",
                "bitmessage://chat/1?from=web",
                "bitmessage://chat/ 1",
                "bitmessage://chat/٣",
                "bitmessage://chat/9223372036854775808",
                "bitmessage://debug/burst?count=100",
                "https://example.com/chat/1",
            )
        for (url in others) assertNull(AppLink.parse(url), url)
    }
}
