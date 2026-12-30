package com.yet1other.bit.feature.tab.settings.page.avatar

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * The crop page after a photo is picked: Close, "Move and zoom" over a circle, the zoom slider, "Saved as 128 × 128 px,
 * 8 KB at most.", Cancel and Use photo. The image comes from the platform picker; the page reports where the circle
 * sits so the photo can be cut and stored.
 *
 * Beyond the code: profile photos come with ADR-016 (M7). There is no Default.
 */
interface AvatarCropComponent {
    val model: Value<Model>

    fun onZoomChanged(zoom: Float)

    /** A drag of the image, in fractions of its size. */
    fun onMoved(dx: Float, dy: Float)

    fun onUsePhotoClicked()

    fun onCancelClicked()

    data class Model(
        /** [minZoom]..[maxZoom]; 1 fits the shorter side into the circle. */
        val zoom: Float,
        val minZoom: Float,
        val maxZoom: Float,
        /** The circle's centre on the image, 0..1 on each axis. */
        val centerX: Float,
        val centerY: Float,
        /** Use photo was pressed; the photo is being cut and stored. */
        val saving: Boolean,
    )

    sealed interface Output {
        data object Done : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): AvatarCropComponent
    }
}
