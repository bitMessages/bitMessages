package com.yet1other.bit.feature.chat.viewer

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.previewSlot
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * For Compose previews and UI tests: three photos, the second with a caption, the last one yours. [jpeg]: what they are
 * read as.
 */
class PreviewPhotoViewerComponent(
    private val jpeg: ByteArray? = null,
    private val onClosed: () -> Unit = {},
) : PhotoViewerComponent {
    private val shown =
        MutableValue(
            PhotoViewerComponent.Model(
                photos =
                    listOf(photo("a", ""), photo("b", "Water point near the north gate"), photo("c", "", mine = true)),
                current = MessageKey("b"),
                canForward = true,
            ),
        )
    override val model: Value<PhotoViewerComponent.Model> = shown
    override val sheetSlot: Value<ChildSlot<*, ForwardComponent>> = MutableValue(previewSlot<ForwardComponent>(null))
    override val events: Flow<PhotoViewerComponent.Event> = MutableSharedFlow()

    private fun photo(key: String, caption: String, mine: Boolean = false) =
        PhotoViewerComponent.Photo(
            MessageKey(key),
            1280,
            960,
            "LEHV6nWB2yk8pyo0adR*.7kCMdnj",
            PeerName("Sam", "3F2A").takeIf { !mine },
            Moment(DayLabel.Today, "14:10"),
            caption,
        )

    override fun onPhotoShown(key: MessageKey) {
        shown.value = shown.value.copy(current = key)
    }

    override suspend fun photo(key: MessageKey): ByteArray? = jpeg

    override fun onSaveClicked() = Unit

    override fun onShareClicked() = Unit

    override fun onShareEnded(path: String) = Unit

    override fun onForwardClicked() = Unit

    override fun onCloseClicked() = onClosed()
}
