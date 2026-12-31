package com.yet1other.bit.ui.screens.chat.component

import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.feature.chat.main.ChatComponent.NoBluetooth
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.Res
import org.jetbrains.compose.resources.StringResource

/** As a sentence, above the field and in a snackbar. */
internal val NoBluetooth.sentence: StringResource
    get() =
        when (this) {
            NoBluetooth.Off -> Res.string.home_chip_bluetooth_off
            NoBluetooth.NotAllowed -> Res.string.home_chip_bluetooth_not_allowed
            NoBluetooth.LocationOff -> Res.string.home_chip_location_off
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
