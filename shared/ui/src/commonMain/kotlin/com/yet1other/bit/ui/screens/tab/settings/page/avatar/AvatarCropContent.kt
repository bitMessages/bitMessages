package com.yet1other.bit.ui.screens.tab.settings.page.avatar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.avatar.AvatarCropComponent
import com.yet1other.bit.feature.tab.settings.page.avatar.PreviewAvatarCropComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_zoom_in
import com.yet1other.bit.resources.ic_zoom_out
import com.yet1other.bit.resources.settings_crop_area_label
import com.yet1other.bit.resources.settings_crop_note
import com.yet1other.bit.resources.settings_crop_title
import com.yet1other.bit.resources.settings_crop_use
import com.yet1other.bit.resources.settings_crop_zoom
import com.yet1other.bit.ui.common.AppLoadingIndicator
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The crop circle; the area around it is dimmed. */
private val CropDiameter = 240.dp

/** The crop area's height. */
private val CropAreaHeight = 300.dp

/** The dim outside the circle (Avatar.dc.html). */
private const val OutsideScrimAlpha = 0.55f

/**
 * The crop page after a photo is picked (Avatar.dc.html): Close and "Move and zoom", the crop area (drag moves, pinch
 * zooms), the zoom slider, "Saved as 128 × 128 px, 8 KB at most.", Cancel and Use photo. The picked image itself is not
 * in the Model, so the area shows the circle over an empty frame. Drags are reported in fractions of the crop area.
 */
@Composable
internal fun AvatarCropContent(component: AvatarCropComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val current by rememberUpdatedState(model)
    val colors = MaterialTheme.colorScheme
    val areaLabel = stringResource(Res.string.settings_crop_area_label)
    val zoomLabel = stringResource(Res.string.settings_crop_zoom)

    Surface(modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = component::onCancelClicked, enabled = !model.saving) {
                    Icon(
                        painterResource(Res.drawable.ic_close),
                        contentDescription = stringResource(Res.string.common_close),
                    )
                }
                Text(
                    text = stringResource(Res.string.settings_crop_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(CropAreaHeight)
                            .background(colors.surfaceContainerHighest)
                            .pointerInput(component) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val m = current
                                    if (m.saving) return@detectTransformGestures
                                    if (zoom != 1f)
                                        component.onZoomChanged((m.zoom * zoom).coerceIn(m.minZoom, m.maxZoom))
                                    if (pan != Offset.Zero && size.width > 0 && size.height > 0) {
                                        component.onMoved(pan.x / size.width, pan.y / size.height)
                                    }
                                }
                            }
                            .semantics { contentDescription = areaLabel },
                ) {
                    val scrim = colors.scrim.copy(alpha = OutsideScrimAlpha)
                    val outline = colors.inverseOnSurface
                    Canvas(Modifier.matchParentSize()) {
                        val radius = CropDiameter.toPx() / 2
                        val circle = Rect(center, radius)
                        val outside =
                            Path().apply {
                                addRect(Rect(Offset.Zero, size))
                                addOval(circle)
                                fillType = PathFillType.EvenOdd
                            }
                        drawPath(outside, scrim)
                        drawCircle(outline, radius, center, style = Stroke(width = 2.dp.toPx()))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ZoomIcon(painterResource(Res.drawable.ic_zoom_out))
                    Slider(
                        value = model.zoom.coerceIn(model.minZoom, model.maxZoom),
                        onValueChange = component::onZoomChanged,
                        enabled = !model.saving,
                        valueRange = model.minZoom..model.maxZoom,
                        modifier = Modifier.weight(1f).semantics { contentDescription = zoomLabel },
                    )
                    ZoomIcon(painterResource(Res.drawable.ic_zoom_in))
                }

                Text(
                    text = stringResource(Res.string.settings_crop_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (model.saving) AppLoadingIndicator(Modifier.size(AppTokens.Size.touchTarget))
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = component::onCancelClicked,
                    shapes = settingsButtonShapes(),
                    enabled = !model.saving,
                ) {
                    Text(stringResource(Res.string.common_cancel))
                }
                Button(
                    onClick = component::onUsePhotoClicked,
                    shapes = settingsButtonShapes(ButtonDefaults.MinHeight),
                    enabled = !model.saving,
                ) {
                    Text(stringResource(Res.string.settings_crop_use))
                }
            }
        }
    }
}

/** The decorative zoom-out and zoom-in marks at the slider's ends. */
@Composable
private fun ZoomIcon(painter: Painter) {
    Icon(
        painter = painter,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(AppTokens.Size.icon),
    )
}

@Preview
@Composable
private fun AvatarCropLightPreview() {
    AppTheme(darkTheme = false) { AvatarCropContent(PreviewAvatarCropComponent()) }
}

@Preview
@Composable
private fun AvatarCropDarkPreview() {
    AppTheme(darkTheme = true) { AvatarCropContent(PreviewAvatarCropComponent(zoom = 1f)) }
}
