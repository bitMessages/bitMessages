package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_empty_hint
import com.yet1other.bit.resources.ic_group
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource

/** The empty list: "No messages yet" and in a line who can read what is written here. */
internal class EmptyWords(val title: String, val body: String, val icon: DrawableResource)

@Composable
internal fun emptyWords(model: Model): EmptyWords =
    when (model.kind) {
        ChatKind.Saved ->
            EmptyWords(
                stringResource(Res.string.saved_title),
                stringResource(Res.string.saved_empty_hint),
                Res.drawable.ic_bookmark,
            )
        ChatKind.Live ->
            EmptyWords(
                stringResource(Res.string.live_empty_title),
                stringResource(Res.string.live_empty_hint),
                Res.drawable.ic_public,
            )
        ChatKind.Group ->
            EmptyWords(
                stringResource(Res.string.chat_empty),
                stringResource(Res.string.groups_empty_hint),
                Res.drawable.ic_group,
            )
        is ChatKind.Private,
        null ->
            EmptyWords(
                stringResource(Res.string.chat_empty),
                stringResource(Res.string.chat_empty_hint),
                Res.drawable.ic_lock,
            )
    }
