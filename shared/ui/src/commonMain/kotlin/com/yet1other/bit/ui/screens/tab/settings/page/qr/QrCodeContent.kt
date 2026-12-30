package com.yet1other.bit.ui.screens.tab.settings.page.qr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Child
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Half
import com.yet1other.bit.feature.tab.settings.page.qr.half
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_back
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_qr_code
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.profile_verify_my_code
import com.yet1other.bit.resources.settings_qr_scan
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.isHugeText
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The QR page: My code or Scan over the whole page, and the pill that goes from one to the other. The pages cross-fade
 * and the mark of the pill slides; with reduced motion all of it only fades. The pill is not there while a scan waits
 * for its answer or shows it.
 */
@Composable
internal fun QrCodeContent(component: QrCodeComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    Box(modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = stack.active.instance,
            transitionSpec = { fadeIn(HalfFade) togetherWith fadeOut(HalfFade) using null },
            contentKey = { it.half },
        ) { child ->
            when (child) {
                is Child.MyCode -> MyCodeHalf(child.component, component::onBackClicked)
                is Child.Scan -> ScanHalf(child.component, component::onBackClicked)
            }
        }
        val shown = stack.active.instance
        if (shown.showsPill()) {
            HalvesPill(
                selected = shown.half,
                onClick = component::onHalfClicked,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
    }
}

/** With reduced motion too. */
private val HalfFade = tween<Float>(durationMillis = 150, easing = LinearEasing)

@Composable
private fun Child.showsPill(): Boolean =
    when (this) {
        is Child.MyCode -> component.model.subscribeAsState().value.outcome == null
        is Child.Scan -> component.model.subscribeAsState().value.step is ScanCodeComponent.Step.Scan
    }

/** What the pill covers at the bottom of a half, without the insets of the system. */
internal val HalvesPillRoom = 104.dp

@Composable
private fun HalvesPill(selected: Half, onClick: (Half) -> Unit, modifier: Modifier = Modifier) {
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    // 0 on My code, 1 on Scan. With reduced motion both marks stand still and fade.
    val at by
        animateFloatAsState(
            if (selected == Half.Scan) 1f else 0f,
            if (motion.reduceMotion) HalfFade else motion.fastSpatial(),
        )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AppTokens.Corner.extraLargeIncreased),
        color = colors.surfaceContainerHigh,
        shadowElevation = AppTokens.Elevation.level2,
        border = FloatingBarDefaults.border(),
    ) {
        Layout(
            content = {
                if (motion.reduceMotion) {
                    PillMark(Modifier.graphicsLayer { alpha = 1f - at })
                    PillMark(Modifier.graphicsLayer { alpha = at })
                } else {
                    PillMark(Modifier)
                }
                Half.entries.forEach { PillHalf(it, selected = it == selected, onClick = { onClick(it) }) }
            },
            modifier = Modifier.padding(4.dp).selectableGroup(),
        ) { all, constraints ->
            val halves = all.takeLast(Half.entries.size)
            val gap = 4.dp.roundToPx()
            val widest = (constraints.maxWidth - gap) / halves.size
            val width = halves.maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }.coerceAtMost(widest)
            val height = halves.maxOf { it.maxIntrinsicHeight(width) }
            val placed = all.map { it.measure(Constraints.fixed(width, height)) }
            val marks = placed.size - halves.size
            layout(width * halves.size + gap * (halves.size - 1), height) {
                placed.take(marks).forEachIndexed { index, mark ->
                    mark.placeRelative(if (marks > 1) index * (width + gap) else (at * (width + gap)).roundToInt(), 0)
                }
                placed.drop(marks).forEachIndexed { index, half -> half.placeRelative(index * (width + gap), 0) }
            }
        }
    }
}

@Composable
private fun PillMark(modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(AppTokens.Corner.extraLarge)))
}

@Composable
private fun PillHalf(half: Half, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color by
        animateColorAsState(
            if (selected) colors.onPrimary else colors.onSurface,
            tween(durationMillis = 150, easing = LinearEasing),
        )
    Row(
        modifier =
            Modifier.clip(RoundedCornerShape(AppTokens.Corner.extraLarge))
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .heightIn(min = AppTokens.Size.touchTarget)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isHugeText) {
            Icon(
                painter =
                    painterResource(
                        if (half == Half.MyCode) Res.drawable.ic_qr_code else Res.drawable.ic_qr_code_scanner,
                    ),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
        Text(
            text =
                stringResource(
                    if (half == Half.MyCode) Res.string.profile_verify_my_code else Res.string.settings_qr_scan,
                ),
            style = MaterialTheme.typography.labelLarge,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}

/** Back and the [title] over a half; they stay while the half scrolls. */
@Composable
internal fun QrTopBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    FloatingTopBar(
        modifier = modifier,
        navigationIcon = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_arrow_back),
                contentDescription = stringResource(Res.string.common_back),
                onClick = onBack,
                style = CircleIconButtonStyle.Surface,
                elevated = false,
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 8.dp, end = 16.dp).semantics { heading() },
            )
        },
    )
}

/** Under [QrTopBar]: 48 dp slots with 4 dp around them. */
internal val QrTopBarRoom = 56.dp

@Preview
@Composable
private fun QrCodeContentPreview() {
    AppTheme(darkTheme = false) { QrCodeContent(PreviewQrCodeComponent()) }
}

@Preview
@Composable
private fun QrCodeContentDarkPreview() {
    AppTheme(darkTheme = true) { QrCodeContent(PreviewQrCodeComponent()) }
}

@Preview(fontScale = 2f)
@Composable
private fun QrCodeContentLargeTextPreview() {
    AppTheme(darkTheme = false) { QrCodeContent(PreviewQrCodeComponent()) }
}

@Preview
@Composable
private fun QrCodeContentScanPreview() {
    AppTheme(darkTheme = false) {
        QrCodeContent(
            PreviewQrCodeComponent(
                Half.Scan,
                scan = PreviewScanCodeComponent(ScanCodeComponent.Step.Scan(ScanCodeComponent.Camera.Allowed)),
            ),
        )
    }
}
