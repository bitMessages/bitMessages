package com.yet1other.bit.ui.screens.tab.settings.page.data.storage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.ui.common.rememberAppMotion

/** The color of a kind in the bar and beside its name; null for texts and keys. */
@Composable
internal fun storageColor(kind: StoredKind?): Color {
    val colors = MaterialTheme.colorScheme
    return when (kind) {
        StoredKind.Photos -> colors.primary
        StoredKind.Voice -> lerp(colors.surfaceBright, colors.primary, 0.55f)
        StoredKind.Files -> colors.tertiary
        StoredKind.Saved -> lerp(colors.surfaceBright, colors.tertiary, 0.5f)
        null -> colors.outline
    }
}

/** A part never gets thinner than this share, or nobody sees it. */
private const val MIN_SHARE = 0.02f

/**
 * What the used space is made of. The sizes are in words beside it, so a screen reader skips it. What is cleared
 * shrinks away.
 */
@Composable
internal fun StorageBar(kinds: Map<StoredKind, Long>, other: Long, height: Dp, modifier: Modifier = Modifier) {
    val total = (kinds.values.sum() + other).coerceAtLeast(1)
    val motion = rememberAppMotion()
    Row(modifier.fillMaxWidth().height(height).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (kind in StoredKind.entries + null) key(kind) {
            val bytes = if (kind == null) other else kinds[kind] ?: 0
            val share by
                animateFloatAsState(
                    targetValue = if (bytes > 0) (bytes.toFloat() / total).coerceAtLeast(MIN_SHARE) else 0f,
                    animationSpec = motion.defaultSpatial(),
                )
            if (share > 0.001f) Box(Modifier.weight(share).fillMaxHeight().background(storageColor(kind)))
        }
    }
}
