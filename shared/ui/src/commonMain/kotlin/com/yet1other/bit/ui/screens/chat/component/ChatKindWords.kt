package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.feature.chat.ChatComponent.Composer
import com.yet1other.bit.feature.chat.ChatComponent.Model
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.chat_rec_review
import com.yet1other.bit.resources.saved_rec_review
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * The words of a chat's kind, and nothing else (ADR-044 §11): the one place of the UI that asks for the kind. What a chat
 * can do comes with the Model, from its capabilities.
 */

/** A chat that is a place and not a person: Saved messages, the Live area. Its title opens nothing. */
internal class ChatPlace(
    val title: String,
    /** bookmark, public: in the title's avatar. */
    val icon: DrawableResource,
    val status: String,
    val statusSpoken: String,
    val statusIcon: DrawableResource,
)

/** Null for a chat with a person, whose title is their name and reach. */
@Composable
internal fun chatPlace(model: Model): ChatPlace? = when (model.kind) {
    ChatKind.Saved -> {
        val here = stringResource(Res.string.saved_only_here)
        ChatPlace(stringResource(Res.string.saved_title), Res.drawable.ic_bookmark, here, here, Res.drawable.ic_smartphone)
    }
    ChatKind.Live -> {
        val inArea = model.inArea ?: 0
        val away = stringResource(Res.string.live_out_of_range)
        ChatPlace(
            title = stringResource(Res.string.live_title),
            icon = Res.drawable.ic_public,
            status = if (inArea == 0) away else pluralStringResource(Res.plurals.live_in_area, inArea, inArea),
            statusSpoken = if (inArea == 0) away else pluralStringResource(Res.plurals.live_in_area_description, inArea, inArea),
            statusIcon = if (inArea == 0) Res.drawable.ic_link_off else Res.drawable.ic_radar,
        )
    }
    is ChatKind.Private, ChatKind.Group, null -> null
}

/** The empty list: "No messages yet" and in a line who can read what is written here. */
internal class EmptyWords(val title: String, val body: String, val icon: DrawableResource)

@Composable
internal fun emptyWords(model: Model): EmptyWords = when (model.kind) {
    ChatKind.Saved ->
        EmptyWords(stringResource(Res.string.saved_title), stringResource(Res.string.saved_empty_hint), Res.drawable.ic_bookmark)
    ChatKind.Live ->
        EmptyWords(stringResource(Res.string.live_empty_title), stringResource(Res.string.live_empty_hint), Res.drawable.ic_public)
    is ChatKind.Private, ChatKind.Group, null ->
        EmptyWords(stringResource(Res.string.chat_empty), stringResource(Res.string.chat_empty_hint), Res.drawable.ic_lock)
}

/** A recorded note that the repository did not take. In Saved messages nothing is sent, so there it was not saved. */
internal fun voiceFailedWords(kind: ChatKind?): StringResource = when (kind) {
    ChatKind.Saved -> Res.string.saved_voice_failed
    is ChatKind.Private, ChatKind.Live, ChatKind.Group, null -> Res.string.chat_voice_send_failed
}

/** A text that the repository did not take; it is still in the field. In Saved messages it was not saved. */
internal fun textFailedWords(kind: ChatKind?): StringResource = when (kind) {
    ChatKind.Saved -> Res.string.saved_text_failed
    is ChatKind.Private, ChatKind.Live, ChatKind.Group, null -> Res.string.chat_send_failed
}

/** The composer's words: whom or what the text is for. */
internal class ComposerWords(
    val hint: String,
    /** The field for a screen reader. */
    val label: String,
    val send: String,
    /** The recorder's send button for a screen reader. */
    val sendVoice: String,
    /** The finished recording for a screen reader; the argument is its length. */
    val reviewVoice: StringResource,
    /** Under a text over the limit. */
    val tooLong: String,
    /** Beside "65 left"; null for none. */
    val limitHint: String?,
)

@Composable
internal fun composerWords(kind: ChatKind?, composer: Composer, peerName: String): ComposerWords =
    composer.editing?.let { editWords(it.caption) } ?: messageWords(kind, composer, peerName)

/** The recorder never opens over an edit, so its two are the usual ones. */
@Composable
private fun editWords(caption: Boolean) = ComposerWords(
    hint = stringResource(if (caption) Res.string.photos_caption else Res.string.composer_hint),
    label = stringResource(if (caption) Res.string.chat_edit_caption_title else Res.string.chat_edit_title),
    send = stringResource(Res.string.chat_edit_save),
    sendVoice = stringResource(Res.string.chat_rec_send),
    reviewVoice = Res.string.chat_rec_review,
    tooLong = stringResource(Res.string.chat_edit_too_long),
    limitHint = null,
)

@Composable
private fun messageWords(kind: ChatKind?, composer: Composer, peerName: String): ComposerWords = when (kind) {
    ChatKind.Saved -> {
        val hint = stringResource(Res.string.saved_composer_hint)
        ComposerWords(
            hint = hint,
            label = hint,
            send = stringResource(Res.string.saved_save),
            sendVoice = stringResource(Res.string.saved_save_voice),
            reviewVoice = Res.string.saved_rec_review,
            tooLong = stringResource(Res.string.chat_too_long),
            limitHint = null,
        )
    }
    ChatKind.Live -> {
        val hint = stringResource(Res.string.live_composer_placeholder)
        ComposerWords(
            hint = hint,
            label = hint,
            send = stringResource(Res.string.live_send),
            sendVoice = stringResource(Res.string.chat_rec_send),
            reviewVoice = Res.string.chat_rec_review,
            tooLong = stringResource(Res.string.live_counter_hint_over),
            limitHint = stringResource(Res.string.live_counter_hint),
        )
    }
    is ChatKind.Private, ChatKind.Group, null -> ComposerWords(
        hint = stringResource(if (composer.toOutbox) Res.string.chat_composer_outbox else Res.string.composer_hint),
        label = stringResource(Res.string.chat_composer_label, peerName),
        send = stringResource(Res.string.chat_send_message),
        sendVoice = stringResource(Res.string.chat_rec_send),
        reviewVoice = Res.string.chat_rec_review,
        tooLong = stringResource(Res.string.chat_too_long),
        limitHint = null,
    )
}
