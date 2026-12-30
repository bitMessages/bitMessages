package com.yet1other.bit.feature.tab.settings.page.avatar

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests. Interactive: zoom and move update the Model. */
class PreviewAvatarCropComponent(zoom: Float = 1.4f) : AvatarCropComponent {
    private val state =
        MutableValue(
            AvatarCropComponent.Model(
                zoom = zoom,
                minZoom = 1f,
                maxZoom = 4f,
                centerX = 0.5f,
                centerY = 0.45f,
                saving = false,
            ),
        )
    override val model: Value<AvatarCropComponent.Model> = state

    override fun onZoomChanged(zoom: Float) {
        val model = state.value
        state.value = model.copy(zoom = zoom.coerceIn(model.minZoom, model.maxZoom))
    }

    override fun onMoved(dx: Float, dy: Float) {
        val model = state.value
        state.value =
            model.copy(
                centerX = (model.centerX - dx).coerceIn(0f, 1f),
                centerY = (model.centerY - dy).coerceIn(0f, 1f),
            )
    }

    override fun onUsePhotoClicked() {
        state.value = state.value.copy(saving = true)
    }

    override fun onCancelClicked() = Unit
}
