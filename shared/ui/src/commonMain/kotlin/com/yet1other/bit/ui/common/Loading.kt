package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_loading
import org.jetbrains.compose.resources.stringResource

/**
 * The M3 Expressive loading indicator (shape morph), 48 dp. [contained] puts it on a primary-container disc. Under
 * reduce motion it shows one static shape instead of the looping morph (A11y-motion canvas): pair it with text that
 * says what is happening. [contentDescription] defaults to "Loading".
 */
@Composable
internal fun AppLoadingIndicator(
    modifier: Modifier = Modifier,
    contained: Boolean = false,
    contentDescription: String = stringResource(Res.string.common_loading),
) {
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    val described = modifier.semantics { this.contentDescription = contentDescription }
    when {
        motion.reduceMotion ->
            StaticIndicator(
                modifier = described,
                shapeColor = if (contained) colors.onPrimaryContainer else colors.primary,
                containerColor = if (contained) colors.primaryContainer else Color.Transparent,
            )
        contained -> ContainedLoadingIndicator(modifier = described)
        else -> LoadingIndicator(modifier = described)
    }
}

@Composable
private fun StaticIndicator(modifier: Modifier, shapeColor: Color, containerColor: Color) {
    val shape = MaterialShapes.SoftBurst.toShape()
    Box(
        modifier =
            modifier
                .size(LoadingIndicatorDefaults.ContainerWidth, LoadingIndicatorDefaults.ContainerHeight)
                .clip(LoadingIndicatorDefaults.containerShape)
                .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(LoadingIndicatorDefaults.IndicatorSize).clip(shape).background(shapeColor))
    }
}
