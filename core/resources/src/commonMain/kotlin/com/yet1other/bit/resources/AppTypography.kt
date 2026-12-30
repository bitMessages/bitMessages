package com.yet1other.bit.resources

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The type scale from theme/tokens.css (size, line height, tracking, weight), plain and emphasized. Default platform
 * font family (Roboto on Android, San Francisco on iOS): no fonts are bundled.
 */
internal val AppTypography: Typography =
    Typography().let { base ->
        Typography(
            displayLarge = base.displayLarge.scale(57, 64, -0.2, 400),
            displayMedium = base.displayMedium.scale(45, 52, 0.0, 400),
            displaySmall = base.displaySmall.scale(36, 44, 0.0, 400),
            headlineLarge = base.headlineLarge.scale(32, 40, 0.0, 400),
            headlineMedium = base.headlineMedium.scale(28, 36, 0.0, 400),
            headlineSmall = base.headlineSmall.scale(24, 32, 0.0, 400),
            titleLarge = base.titleLarge.scale(22, 28, 0.0, 400),
            titleMedium = base.titleMedium.scale(16, 24, 0.2, 500),
            titleSmall = base.titleSmall.scale(14, 20, 0.1, 500),
            bodyLarge = base.bodyLarge.scale(16, 24, 0.5, 400),
            bodyMedium = base.bodyMedium.scale(14, 20, 0.2, 400),
            bodySmall = base.bodySmall.scale(12, 16, 0.4, 400),
            labelLarge = base.labelLarge.scale(14, 20, 0.1, 500),
            labelMedium = base.labelMedium.scale(12, 16, 0.5, 500),
            labelSmall = base.labelSmall.scale(11, 16, 0.5, 500),
            displayLargeEmphasized = base.displayLargeEmphasized.scale(57, 64, 0.0, 500),
            displayMediumEmphasized = base.displayMediumEmphasized.scale(45, 52, 0.0, 500),
            displaySmallEmphasized = base.displaySmallEmphasized.scale(36, 44, 0.0, 500),
            headlineLargeEmphasized = base.headlineLargeEmphasized.scale(32, 40, 0.0, 500),
            headlineMediumEmphasized = base.headlineMediumEmphasized.scale(28, 36, 0.0, 500),
            headlineSmallEmphasized = base.headlineSmallEmphasized.scale(24, 32, 0.0, 500),
            titleLargeEmphasized = base.titleLargeEmphasized.scale(22, 28, 0.0, 500),
            titleMediumEmphasized = base.titleMediumEmphasized.scale(16, 24, 0.15, 700),
            titleSmallEmphasized = base.titleSmallEmphasized.scale(14, 20, 0.1, 700),
            bodyLargeEmphasized = base.bodyLargeEmphasized.scale(16, 24, 0.15, 500),
            bodyMediumEmphasized = base.bodyMediumEmphasized.scale(14, 20, 0.25, 500),
            bodySmallEmphasized = base.bodySmallEmphasized.scale(12, 16, 0.4, 500),
            labelLargeEmphasized = base.labelLargeEmphasized.scale(14, 20, 0.1, 700),
            labelMediumEmphasized = base.labelMediumEmphasized.scale(12, 16, 0.5, 700),
            labelSmallEmphasized = base.labelSmallEmphasized.scale(11, 16, 0.5, 700),
        )
    }

/** tokens.css gives px; on the canvas 1 px = 1 dp, so 1 sp here. Tracking px over sp. */
private fun TextStyle.scale(size: Int, lineHeight: Int, tracking: Double, weight: Int): TextStyle =
    copy(
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = tracking.sp,
        fontWeight = FontWeight(weight),
    )
