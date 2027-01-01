package com.yet1other.bit.ui.screens.call.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.yet1other.bit.feature.root.main.RootComponent.CallChild
import com.yet1other.bit.ui.common.AppMotion
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How the page of a call comes and goes: out of the corner where its tile stands, and back into it. */
@Stable
internal class CallPageMotion {
    /** 0: as small as the tile. 1: the whole screen. */
    private val size = Animatable(0f)
    private val alpha = Animatable(0f)
    private var wanted by mutableStateOf(false)

    val isShown: Boolean by derivedStateOf { wanted || alpha.value > 0f }

    /** Nothing of what is behind it can be seen. */
    val covers: Boolean by derivedStateOf { wanted && alpha.value == 1f && size.value == 1f && !size.isRunning }

    /** [leaves]: the call is over and the page goes as it is. */
    suspend fun show(open: Boolean, leaves: Boolean, motion: AppMotion) = coroutineScope {
        wanted = open
        launch { alpha.animateTo(if (open) 1f else 0f, motion.fastEffects()) }
        when {
            motion.reduceMotion -> size.snapTo(1f) // Only the fade.
            !leaves -> size.animateTo(if (open) 1f else 0f, motion.defaultSpatial())
        }
    }

    fun GraphicsLayerScope.draw() {
        val now = this@CallPageMotion.size.value
        alpha = this@CallPageMotion.alpha.value
        scaleX = lerp(TILE_SCALE, 1f, now)
        scaleY = scaleX
        transformOrigin = TileCorner
        if (now < 1f) {
            shape = RoundedCornerShape(TileCornerRadius * (1f - now).coerceIn(0f, 1f))
            clip = true
        }
    }

    private companion object {
        const val TILE_SCALE = 0.28f
        val TileCorner = TransformOrigin(0.82f, 0.12f)
        val TileCornerRadius = 64.dp
    }
}

/** Anew for each [call]. */
@Composable
internal fun rememberCallPageMotion(call: CallChild?, open: Boolean, leaves: Boolean): CallPageMotion {
    val motion by rememberUpdatedState(rememberAppMotion())
    val page = remember(call) { CallPageMotion() }
    LaunchedEffect(page, open, leaves) { page.show(open, leaves, motion) }
    return page
}
