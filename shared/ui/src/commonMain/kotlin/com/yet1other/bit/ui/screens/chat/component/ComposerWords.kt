package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.feature.chat.main.ChatComponent.Composer
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_rec_review
import com.yet1other.bit.resources.saved_rec_review
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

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
private fun editWords(caption: Boolean) =
    ComposerWords(
        hint = stringResource(if (caption) Res.string.photos_caption else Res.string.composer_hint),
        label = stringResource(if (caption) Res.string.chat_edit_caption_title else Res.string.chat_edit_title),
        send = stringResource(Res.string.chat_edit_save),
        sendVoice = stringResource(Res.string.chat_rec_send),
        reviewVoice = Res.string.chat_rec_review,
        tooLong = stringResource(Res.string.chat_edit_too_long),
        limitHint = null,
    )

@Composable
private fun messageWords(kind: ChatKind?, composer: Composer, peerName: String): ComposerWords =
    when (kind) {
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
        is ChatKind.Private,
        ChatKind.Group,
        null ->
            ComposerWords(
                hint =
                    stringResource(
                        if (composer.toOutbox) Res.string.chat_composer_outbox else Res.string.composer_hint,
                    ),
                label = stringResource(Res.string.chat_composer_label, peerName),
                send = stringResource(Res.string.chat_send_message),
                sendVoice = stringResource(Res.string.chat_rec_send),
                reviewVoice = Res.string.chat_rec_review,
                tooLong = stringResource(Res.string.chat_too_long),
                limitHint = null,
            )
    }
