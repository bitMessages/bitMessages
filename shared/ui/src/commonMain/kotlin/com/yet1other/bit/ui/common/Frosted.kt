package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * The frosted bar look, as in Telegram: what scrolls under the bar is blurred 24 dp and tinted with [color]
 * at 70 %. Below Android 12, and with iOS Reduce Transparency ([blur] false), there is no blur, so the tint goes to
 * 94 % to keep the bar readable.
 */
internal fun frostedBarStyle(color: Color, blur: Boolean = true): HazeBlurStyle = HazeBlurStyle {
    if (!blur) blurEnabled(false)
    blurRadius(24.dp)
    noiseFactor(0f)
    backgroundColor(color)
    colorEffects(listOf(HazeColorEffect.tint(color.copy(alpha = 0.70f))))
    fallbackColorEffect(HazeColorEffect.tint(color.copy(alpha = 0.94f)))
}

/**
 * A frosted background for a bar over content that carries `hazeSource(state)`: the bar's whole box (status
 * bar or navigation bar area included, when the bar pads for them itself) shows the content blurred.
 */
@Composable
internal fun Modifier.frostedBar(state: HazeState, color: Color): Modifier {
    val solid = rememberReduceTransparency()
    val style = remember(color, solid) { frostedBarStyle(color, blur = !solid) }
    return this.hazeBlur(HazeInput.Sources(state), style = style)
}
