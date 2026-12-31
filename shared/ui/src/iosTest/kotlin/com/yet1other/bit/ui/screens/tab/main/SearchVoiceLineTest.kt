package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_body_needs_update
import com.yet1other.bit.resources.chat_kind_photo
import com.yet1other.bit.resources.home_preview_file
import com.yet1other.bit.resources.home_preview_photo
import com.yet1other.bit.resources.home_preview_voice
import com.yet1other.bit.ui.screens.tab.main.search.SearchList
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/** A last message without a text has the words of the Chats row in search too. */
@OptIn(ExperimentalTestApi::class)
class SearchVoiceLineTest {

    @Test
    fun aVoiceNoteAndContentOfALaterBuildAreNamed() = runComposeUiTest {
        val hits =
            listOf(
                hit(1, ChatKind.Saved).copy(voice = "0:04"),
                hit(2, ChatKind.Private("0D44")).copy(voice = "0:13"),
                hit(3, ChatKind.Private("91C0")).copy(needsUpdate = true),
                hit(4, ChatKind.Private("3F2A")).copy(photo = true),
                hit(5, ChatKind.Private("7C41")).copy(photo = true, line = "Water point", lineMatch = 0..4),
                hit(6, ChatKind.Private("5B10")).copy(file = "trail-map.pdf", line = "Camp", lineMatch = 0..3),
            )
        val search = PreviewSearchComponent(PreviewSearchComponent.empty().copy(everyone = hits))
        setContent { AppTheme(darkTheme = false) { SearchList(search, PaddingValues()) } }

        onNodeWithText(runBlocking { getString(Res.string.home_preview_voice, "0:04") }, useUnmergedTree = true)
            .assertExists()
        onNodeWithText(runBlocking { getString(Res.string.home_preview_voice, "0:13") }, useUnmergedTree = true)
            .assertExists()
        onNodeWithText(runBlocking { getString(Res.string.chat_body_needs_update) }, useUnmergedTree = true)
            .assertExists()
        onNodeWithText(runBlocking { getString(Res.string.chat_kind_photo) }, useUnmergedTree = true).assertExists()
        onNodeWithText(runBlocking { getString(Res.string.home_preview_photo, "Water point") }, useUnmergedTree = true)
            .assertExists()
        onNodeWithText(
                runBlocking { getString(Res.string.home_preview_file, "trail-map.pdf", "Camp") },
                useUnmergedTree = true,
            )
            .assertExists()
    }

    private fun hit(id: Long, kind: ChatKind) =
        SearchComponent.ChatHit(
            id = ChatId(id),
            name = (kind as? ChatKind.Private)?.let { PeerName("Levan", it.peerCode) },
            initials = "L",
            colorIndex = 1,
            nearby = false,
            nicknameMatch = null,
            codeMatch = null,
            line = "",
            lineMatch = null,
            avatar = null,
            kind = kind,
        )
}
