package com.yet1other.bit.feature.chat.photos.mapper

import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.feature.chat.main.mapper.counterOf
import com.yet1other.bit.feature.chat.photos.PhotosComponent
import com.yet1other.bit.feature.chat.photos.PhotosComponent.PhotoStatus
import com.yet1other.bit.feature.chat.photos.store.PhotosStore

internal fun PhotosStore.State.toModel(): PhotosComponent.Model =
    PhotosComponent.Model(
        photos =
            photos.map { chosen ->
                when (val result = chosen.result) {
                    null -> PhotosComponent.Photo(chosen.key, PhotoStatus.Preparing)
                    PhotosStore.Result.Unreadable -> PhotosComponent.Photo(chosen.key, PhotoStatus.Unreadable)
                    is PhotosStore.Result.Ready ->
                        PhotosComponent.Photo(chosen.key, PhotoStatus.Ready, result.photo.width, result.photo.height)
                }
            },
        caption = caption,
        counter = counterOf(caption, PhotoLimits.MAX_CAPTION_BYTES),
        canSend = canSend,
        sending = sending,
        notSent = notSent,
        leftOut = leftOut,
    )
