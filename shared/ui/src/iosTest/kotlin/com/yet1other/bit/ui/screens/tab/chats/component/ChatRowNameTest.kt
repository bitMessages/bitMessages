package com.yet1other.bit.ui.screens.tab.chats.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_body_needs_update
import com.yet1other.bit.resources.chat_typing
import com.yet1other.bit.resources.home_preview_photo
import com.yet1other.bit.resources.home_preview_voice
import com.yet1other.bit.resources.live_nickname_fingerprint
import com.yet1other.bit.resources.you_prefix
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/** ADR-055 §2: "nick #CODE" in a chat row. A long nickname is cut, the code never. */
@OptIn(ExperimentalTestApi::class)
class ChatRowNameTest {

    private fun ComposeUiTest.show(row: ChatsComponent.Row, fontScale: Float) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                AppTheme(darkTheme = false) {
                    // What a 320 dp phone leaves next to the avatar.
                    Box(Modifier.width(ROOM.dp).testTag("line")) { NameLine(row) }
                }
            }
        }
        waitForIdle()
    }

    private fun SemanticsNode.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>()
            .also {
                config[SemanticsActions.GetTextLayoutResult].action!!(it)
            }
            .single()

    @Test
    fun aLongNicknameIsCutAndTheCodeIsWhole() {
        for (nickname in listOf("Mariam Beridze from the north side", "Wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww")) {
            for (fontScale in listOf(1f, 1.3f, 2f)) {
                for (row in listOf(row(nickname), row(nickname).copy(pinned = true, muted = true, unread = 3))) {
                    runComposeUiTest {
                        show(row, fontScale)
                        val case = "$nickname at $fontScale, pinned ${row.pinned}"
                        val name = onNodeWithText(nickname).fetchSemanticsNode()
                        val code = onNodeWithText("#3F2A").fetchSemanticsNode()
                        assertTrue(
                            name.layout().let { it.isLineEllipsized(it.lineCount - 1) || it.lineCount > 1 },
                            case,
                        )
                        assertTrue(
                            code.layout().let { !it.isLineEllipsized(0) && it.getLineRight(0) <= it.size.width },
                            case,
                        )
                        assertTrue(
                            name.boundsInRoot.width > 0f && name.boundsInRoot.right <= code.boundsInRoot.left,
                            case,
                        )
                        assertTrue(
                            code.boundsInRoot.right <= ROOM,
                            "$case: the code ends at ${code.boundsInRoot.right}",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun aPeerWithoutANicknameIsTheCodeAlone() = runComposeUiTest {
        show(row(nickname = null), fontScale = 1f)

        onNodeWithText("3F2A").assertExists()
        onAllNodesWithText("#3F2A").assertCountEquals(0)
    }

    @Test
    fun aScreenReaderHearsTheNameAndTheCode() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) { ChatRow(row("Nino"), onClick = {}, modifier = Modifier.testTag("row")) }
        }
        waitForIdle()

        val spoken = runBlocking { getString(Res.string.live_nickname_fingerprint, "\u2068Nino\u2069", "3F2A") }
        onNodeWithContentDescription(spoken, substring = true).assertExists()
    }

    /** B8: as in the chat's header. */
    @Test
    fun whileThePeerTypesTheRowSaysSoInPlaceOfTheLastMessage() = runComposeUiTest {
        val last =
            ChatsComponent.Preview.Message("On my way", mine = true, sender = null, status = ChatsComponent.Status.Sent)
        val shown = mutableStateOf(row("Nino").copy(preview = last))
        setContent {
            AppTheme(darkTheme = false) {
                Column {
                    ChatRow(shown.value, onClick = {})
                    PreviewLine(shown.value, showUnread = true)
                }
            }
        }
        waitForIdle()
        val typing = runBlocking { getString(Res.string.chat_typing) }
        onAllNodesWithText(typing).assertCountEquals(0)

        shown.value = shown.value.copy(typing = true)
        waitForIdle()
        onNodeWithText(typing).assertExists()
        onAllNodesWithText("On my way").assertCountEquals(0)
        onNodeWithContentDescription(typing, substring = true).assertExists()
        onAllNodesWithContentDescription("On my way", substring = true).assertCountEquals(0)
    }

    /** The row's label says what the row shows, also when the last message has no text. */
    @Test
    fun aScreenReaderHearsYourVoiceNoteAndYourMessageThatNeedsAnUpdate() {
        val note =
            ChatsComponent.Preview.Message(
                "",
                mine = true,
                sender = null,
                status = ChatsComponent.Status.Sent,
                voice = "0:12",
            )
        val saved =
            row(nickname = null).copy(kind = ChatKind.Saved, reach = ChatsComponent.Reach.OnThisPhone, peer = null)
        val voice = runBlocking { getString(Res.string.home_preview_voice, "0:12") }
        val update = runBlocking { getString(Res.string.chat_body_needs_update) }
        val photo = runBlocking { getString(Res.string.home_preview_photo, "Water point") }
        for ((row, words) in
            listOf(
                row("Nino").copy(preview = note) to voice,
                saved.copy(preview = note.copy(status = null)) to voice,
                row("Nino").copy(preview = note.copy(voice = null, needsUpdate = true)) to update,
                row("Nino").copy(preview = note.copy(text = "Water point", voice = null, photo = true)) to photo,
            )) runComposeUiTest {
            setContent { AppTheme(darkTheme = false) { ChatRow(row, onClick = {}) } }
            waitForIdle()

            val spoken = runBlocking { getString(Res.string.you_prefix, words) }
            onNodeWithContentDescription(spoken, substring = true).assertExists()
        }
    }

    private companion object {
        const val ROOM = 232f

        fun row(nickname: String?) =
            ChatsComponent.Row(
                id = ChatId(7),
                name = nickname ?: "3F2A",
                initials = "N",
                colorIndex = 0,
                kind = ChatKind.Private(peerCode = "3F2A"),
                reach = ChatsComponent.Reach.Nearby,
                pinned = false,
                muted = false,
                unread = 0,
                preview = null,
                time = ChatsComponent.Time.Today("14:20"),
                peer = PeerName(nickname, "3F2A"),
                avatar = Avatar.Letter(color = 3),
            )
    }
}
