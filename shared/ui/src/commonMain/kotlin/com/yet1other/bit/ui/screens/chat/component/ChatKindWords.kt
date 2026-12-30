package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.chat.main.ChatComponent.Composer
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.feature.chat.main.ChatComponent.NoBluetooth
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_meta_join
import com.yet1other.bit.resources.chat_rec_review
import com.yet1other.bit.resources.groups_empty_hint
import com.yet1other.bit.resources.groups_in_reach
import com.yet1other.bit.resources.groups_members
import com.yet1other.bit.resources.groups_open_info
import com.yet1other.bit.resources.groups_removed_title
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_link_off
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.saved_rec_review
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * The words of a chat's kind, and nothing else (ADR-044 §11): the one place of the UI that asks for the kind. What a chat
 * can do comes with the Model, from its capabilities.
 */

/** A chat that is not with one person: Saved messages, the Live area, a group. */
internal class ChatPlace(
    val title: String,
    val avatar: @Composable () -> Unit,
    val status: String,
    val statusSpoken: String,
    val statusIcon: DrawableResource,
    /** What a tap on the title does, for a screen reader; null when it opens nothing. */
    val opens: String? = null,
    val muted: Boolean = false,
)

private val NoBluetooth.title: StringResource
    get() =
        when (this) {
            NoBluetooth.Off -> Res.string.home_bt_off_title
            NoBluetooth.NotAllowed -> Res.string.home_bt_denied_title
            NoBluetooth.LocationOff -> Res.string.home_location_off_title
        }

/** As a sentence, above the field and in a snackbar. */
internal val NoBluetooth.sentence: StringResource
    get() =
        when (this) {
            NoBluetooth.Off -> Res.string.home_chip_bluetooth_off
            NoBluetooth.NotAllowed -> Res.string.home_chip_bluetooth_not_allowed
            NoBluetooth.LocationOff -> Res.string.home_chip_location_off
        }

/** Null for a chat with a person, whose title is their name and reach. */
@Composable
internal fun chatPlace(model: Model): ChatPlace? =
    when (model.kind) {
        ChatKind.Saved -> {
            val here = stringResource(Res.string.saved_only_here)
            ChatPlace(
                stringResource(Res.string.saved_title),
                { PlaceAvatar(Res.drawable.ic_bookmark) },
                here,
                here,
                Res.drawable.ic_smartphone,
            )
        }
        ChatKind.Live -> {
            val inArea = model.inArea
            val missing = model.noBluetooth
            // Without a number, what is known: what is in the way, else only that the chat is public.
            val words =
                when {
                    missing != null -> stringResource(missing.title)
                    inArea == null -> stringResource(Res.string.live_public)
                    inArea == 0 -> stringResource(Res.string.live_out_of_range)
                    else -> null
                }
            ChatPlace(
                title = stringResource(Res.string.live_title),
                avatar = { PlaceAvatar(Res.drawable.ic_public) },
                status = words ?: pluralStringResource(Res.plurals.live_in_area, inArea ?: 0, inArea ?: 0),
                statusSpoken =
                    words ?: pluralStringResource(Res.plurals.live_in_area_description, inArea ?: 0, inArea ?: 0),
                statusIcon =
                    when {
                        missing == NoBluetooth.LocationOff -> Res.drawable.ic_location_off
                        missing != null -> Res.drawable.ic_bluetooth_disabled
                        inArea == 0 -> Res.drawable.ic_link_off
                        else -> Res.drawable.ic_radar
                    },
            )
        }
        ChatKind.Group ->
            model.group?.let { group ->
                val status =
                    stringResource(
                        Res.string.chat_meta_join,
                        pluralStringResource(Res.plurals.groups_members, group.members, group.members),
                        stringResource(Res.string.groups_in_reach, group.reachable),
                    )
                groupPlace(
                    name = group.name,
                    avatar = group.avatar,
                    // Whoever is out of the group reaches nobody in it.
                    status =
                        if (group.membership == GroupMembership.Member) status
                        else stringResource(Res.string.groups_removed_title),
                    statusIcon =
                        if (group.membership != GroupMembership.Member || group.reachable == 0) Res.drawable.ic_link_off
                        else Res.drawable.ic_radar,
                    opens =
                        if (group.membership == GroupMembership.Member) stringResource(Res.string.groups_open_info)
                        else null,
                    muted = model.peer.muted,
                )
            }
        is ChatKind.Private,
        null -> null
    }

private fun groupPlace(
    name: String,
    avatar: Avatar?,
    status: String,
    statusIcon: DrawableResource,
    opens: String? = null,
    muted: Boolean = false,
) =
    ChatPlace(
        title = name,
        avatar = { GroupAvatar(name, avatar, AvatarSize.Small) },
        status = status,
        statusSpoken = status,
        statusIcon = statusIcon,
        opens = opens,
        muted = muted,
    )

/** The title's avatar of a place: a 32 dp circle with its icon. */
@Composable
private fun PlaceAvatar(icon: DrawableResource) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(AvatarSize.Small).clip(CircleShape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
    }
}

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

/** A recorded note that the repository did not take. In Saved messages nothing is sent, so there it was not saved. */
internal fun voiceFailedWords(kind: ChatKind?): StringResource =
    when (kind) {
        ChatKind.Saved -> Res.string.saved_voice_failed
        is ChatKind.Private,
        ChatKind.Live,
        ChatKind.Group,
        null -> Res.string.chat_voice_send_failed
    }

/** A text that the repository did not take; it is still in the field. In Saved messages it was not saved. */
internal fun textFailedWords(kind: ChatKind?): StringResource =
    when (kind) {
        ChatKind.Saved -> Res.string.saved_text_failed
        is ChatKind.Private,
        ChatKind.Live,
        ChatKind.Group,
        null -> Res.string.chat_send_failed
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
