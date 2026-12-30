package com.yet1other.bit.feature.chat.sendfile.mapper

import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.main.mapper.counterOf
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent
import com.yet1other.bit.feature.chat.sendfile.store.SendFileStore

internal fun SendFileStore.State.toModel(): SendFileComponent.Model =
    SendFileComponent.Model(
        file =
            when (file) {
                null -> SendFileComponent.File.Reading
                is SendFileStore.Read.Ready -> SendFileComponent.File.Ready(file.name, file.size)
                SendFileStore.Read.TooLarge -> SendFileComponent.File.TooLarge
                SendFileStore.Read.Unreadable -> SendFileComponent.File.Unreadable
            },
        caption = caption,
        counter = counterOf(caption, FileLimits.MAX_CAPTION_BYTES),
        canSend = canSend,
        sending = sending,
        notSent = notSent,
    )
