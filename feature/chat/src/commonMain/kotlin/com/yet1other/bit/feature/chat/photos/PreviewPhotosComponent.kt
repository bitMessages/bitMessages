package com.yet1other.bit.feature.chat.photos

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.feature.chat.main.mapper.counterOf
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Model
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Output
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Photo
import com.yet1other.bit.feature.chat.photos.PhotosComponent.PhotoStatus

/** For Compose previews and UI tests. [read] gives the pictures. */
class PreviewPhotosComponent(
    photos: List<Photo> =
        listOf(
            Photo("0", PhotoStatus.Ready, 1280, 960),
            Photo("1", PhotoStatus.Preparing),
            Photo("2", PhotoStatus.Unreadable),
        ),
    caption: String = "",
    leftOut: Boolean = false,
    notSent: Boolean = false,
    sending: Boolean = false,
    private val read: (key: String) -> ByteArray? = { null },
    private val onOutput: (Output) -> Unit = {},
) : PhotosComponent {

    private val current =
        MutableValue(
            Model(
                    photos,
                    caption,
                    counterOf(caption, PhotoLimits.MAX_CAPTION_BYTES),
                    canSend = false,
                    sending,
                    notSent,
                    leftOut,
                )
                .withSend(),
        )
    override val model: Value<Model> = current

    override fun onRemoveClicked(key: String) {
        current.value = current.value.run { copy(photos = this.photos.filter { it.key != key }) }.withSend()
        if (current.value.photos.isEmpty()) onOutput(Output.Closed)
    }

    override fun onCaptionChanged(caption: String) {
        current.value =
            current.value
                .copy(caption = caption, counter = counterOf(caption, PhotoLimits.MAX_CAPTION_BYTES))
                .withSend()
    }

    override fun onSendClicked() = onOutput(Output.Sent)

    override fun onCloseClicked() {
        if (!model.value.sending) onOutput(Output.Closed)
    }

    override fun photo(key: String): ByteArray? = read(key)

    private fun Model.withSend(): Model =
        copy(
            canSend =
                !sending &&
                    photos.any { it.status == PhotoStatus.Ready } &&
                    photos.none { it.status == PhotoStatus.Preparing } &&
                    counter?.over != true,
        )
}
