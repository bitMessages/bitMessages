package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.ChatComponent.Author
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AvatarPalette
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.screens.chat.component.QuoteWho
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * ADR-055, step F: who writes in the Live area. The name stands above a run of bubbles, the avatar beside its last one.
 */
@OptIn(ExperimentalTestApi::class)
class LiveAuthorsTest {

    private fun ComposeUiTest.show(state: State, dark: Boolean): PreviewChatComponent {
        val chat = PreviewChatComponent(state)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                AppTheme(darkTheme = dark, reduceMotion = true) {
                    Box(Modifier.requiredSize(WIDTH.dp, 800.dp).testTag("chat")) { ChatContent(chat) }
                }
            }
        }
        waitForIdle()
        return chat
    }

    private fun PreviewChatComponent.messages() = model.value.items.filterIsInstance<Item.Message>()

    private fun ComposeUiTest.pixels(): PixelMap = onNodeWithTag("chat").captureToImage().toPixelMap()

    private fun ComposeUiTest.bubble(text: String): Rect =
        onNode(hasContentDescription(text, substring = true) and hasContentDescription("14:1", substring = true))
            .fetchSemanticsNode()
            .boundsInRoot

    /**
     * The circles of [author] beside the bubbles, from top to bottom: where the left edge of one crosses a line of
     * pixels.
     */
    private fun PixelMap.avatars(author: Author): List<IntRange> {
        val circle = AvatarPalette.colors[author.avatar.color].container
        val rows =
            (0..<height).filter { y ->
                val at = this[AVATAR_EDGE, y]
                listOf(at.red - circle.red, at.green - circle.green, at.blue - circle.blue).all { it in -0.02f..0.02f }
            }
        return rows
            .fold(emptyList<IntRange>()) { runs, y ->
                if (runs.lastOrNull()?.last == y - 1) runs.dropLast(1) + listOf(runs.last().first..y)
                else runs + listOf(y..y)
            }
            .filter { it.last - it.first > 8 } // Not a pixel of something else that has the colour by chance.
    }

    private fun checkAvatars(state: State) {
        for (dark in listOf(false, true)) {
            runComposeUiTest {
                val messages = show(state, dark).messages()
                val pixels = pixels()
                val ends = messages.filterIndexed { i, message ->
                    message.author != null && messages.getOrNull(i + 1)?.joined != true
                }
                assertTrue(ends.size < messages.count { it.author != null }, "a run of several bubbles is in the list")
                for (author in ends.mapNotNull { it.author }.distinct()) {
                    val beside =
                        ends.filter { it.author == author }.map { bubble((it.body as ChatComponent.Body.Text).text) }
                    val avatars = pixels.avatars(author)
                    assertEquals(beside.size, avatars.size, "${author.name}, dark $dark: $avatars")
                    beside.zip(avatars).forEach { (bubble, avatar) ->
                        val middle = (avatar.first + avatar.last) / 2f
                        assertEquals(
                            bubble.bottom - 16f,
                            middle,
                            absoluteTolerance = 2f,
                            message = "${author.name}, dark $dark",
                        )
                        assertEquals(16f + 32f + 8f, bubble.left, "the bubble leaves room for the avatar")
                    }
                }
            }
        }
    }

    @Test fun theAvatarStandsOnceBesideTheLastBubbleOfARun() = checkAvatars(State.Live)

    @Test fun aLongARightToLeftAndNoNicknameHaveTheirAvatarToo() = checkAvatars(State.LiveNames)

    @Test
    fun aTapOnTheAvatarOpensTheAuthorsMenu() = runComposeUiTest {
        val chat = show(State.Live, dark = false)
        val last = bubble("Mine is at 5%")

        onNodeWithTag("chat").performTouchInput { click(Offset(32f, last.bottom - 16f)) }
        waitForIdle()

        assertEquals(MessageKey("l2"), assertIs<ChatComponent.Menu.Author>(chat.menuSlot.value.child?.instance).message)
        onNodeWithContentDescription("Mine is at 5%", substring = true).assertExists()
    }

    /** The name line and the quote, in what a 320 dp phone leaves for them. */
    @Test
    fun theCodeStaysWholeAndBehindTheNickname() {
        for (dark in listOf(false, true)) for (quoted in listOf(false, true)) for (fontScale in listOf(1f, 2f)) {
            val messages = PreviewChatComponent(State.LiveNames).messages()
            for (message in messages.distinctBy { it.author }) runComposeUiTest {
                val author = checkNotNull(message.author)
                val case = "${author.name}, dark $dark, quote $quoted, font $fontScale"
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                        AppTheme(darkTheme = dark) {
                            Box(Modifier.requiredSize(ROOM.dp, 80.dp).testTag("line")) {
                                if (quoted) {
                                    QuoteWho(
                                        ChatComponent.Quote(
                                            message.key,
                                            mine = false,
                                            message.body,
                                            author = author.name,
                                            avatar = author.avatar,
                                        ),
                                        peerName = "",
                                        color = Color.Gray,
                                    )
                                } else {
                                    PeerNameLine(author.name, MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
                waitForIdle()
                val line = onNodeWithTag("line").fetchSemanticsNode()
                val texts = line.texts()
                if (quoted)
                    assertTrue(texts.first().boundsInRoot.left >= line.boundsInRoot.left + 20f, "$case: no avatar")
                if (author.name.nickname == null) {
                    assertTrue(author.name.code in texts.last().text(), case)
                } else {
                    val (nickname, code) = texts.takeLast(2)
                    assertEquals(author.name.nickname, nickname.text(), case)
                    assertEquals("#${author.name.code}", code.text(), case)
                    assertTrue(
                        nickname.boundsInRoot.right <= code.boundsInRoot.left,
                        "$case: the code is not behind the nickname",
                    )
                    assertTrue(
                        code.layout().let { !it.isLineEllipsized(0) && it.getLineRight(0) <= it.size.width },
                        "$case: the code is cut",
                    )
                    assertTrue(code.boundsInRoot.right <= line.boundsInRoot.left + ROOM, "$case: the code ends outside")
                }
            }
        }
    }

    /** The texts under this node; an avatar has none for screen readers. */
    private fun SemanticsNode.texts(): List<SemanticsNode> = children.flatMap { child ->
        if (SemanticsActions.GetTextLayoutResult in child.config) listOf(child) else child.texts()
    }

    private fun SemanticsNode.text() = layout().layoutInput.text.text

    private fun SemanticsNode.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>()
            .also {
                config[SemanticsActions.GetTextLayoutResult].action!!(it)
            }
            .single()

    private companion object {
        const val WIDTH = 320f
        const val ROOM = 200f

        /** 3 px inside the left edge of an avatar: past its 1 dp line, before the glyph. */
        const val AVATAR_EDGE = 16 + 3
    }
}
