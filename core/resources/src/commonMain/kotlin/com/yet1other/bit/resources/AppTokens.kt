package com.yet1other.bit.resources

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Design tokens from theme/tokens.css that MaterialTheme has no slot for: spacing, corners, elevation levels, state
 * opacities and a few fixed sizes. Colors, type and shapes live in MaterialTheme.
 */
object AppTokens {

    /** The spacing scale (space25 = 2 dp ... space900 = 72 dp). */
    object Spacing {
        val space0 = 0.dp
        val space25 = 2.dp
        val space50 = 4.dp
        val space75 = 6.dp
        val space100 = 8.dp
        val space125 = 10.dp
        val space150 = 12.dp
        val space200 = 16.dp
        val space300 = 24.dp
        val space400 = 32.dp
        val space500 = 40.dp
        val space600 = 48.dp
        val space700 = 56.dp
        val space800 = 64.dp
        val space900 = 72.dp
    }

    /** Corner radii. MaterialTheme.shapes carries the same values as shapes; full is CircleShape. */
    object Corner {
        val none = 0.dp
        val extraSmall = 4.dp
        val small = 8.dp
        val medium = 12.dp
        val large = 16.dp
        val largeIncreased = 20.dp
        val extraLarge = 28.dp
        val extraLargeIncreased = 32.dp
        val extraExtraLarge = 48.dp
    }

    /** Elevation levels 0 to 5 as shadow elevation (M3: 0, 1, 3, 6, 8, 12 dp). */
    object Elevation {
        val level0 = 0.dp
        val level1 = 1.dp
        val level2 = 3.dp
        val level3 = 6.dp
        val level4 = 8.dp
        val level5 = 12.dp
    }

    /** State layer, disabled and scrim opacities. */
    object Opacity {
        const val hover = 0.08f
        const val focus = 0.10f
        const val pressed = 0.10f
        const val dragged = 0.16f
        const val disabledContent = 0.38f
        const val disabledContainer = 0.10f
        const val scrim = 0.32f
        /** An own reaction or message that is not delivered yet. */
        const val pending = 0.5f
    }

    /** Fixed sizes the design repeats. */
    object Size {
        /** Minimum touch target on both platforms. */
        val touchTarget = 48.dp
        /** Floating circle buttons and the title pill. */
        val floatingControl = 40.dp
        /** The floating composer field's minimum height. */
        val composerField = 48.dp
        /** The search app bar's minimum height. */
        val searchBar = 56.dp
        /** Reaction chip visual height. */
        val reactionChip = 28.dp
        val iconSmall = 16.dp
        val iconMedium = 20.dp
        val icon = 24.dp
        val iconLarge = 32.dp
        /** Focus ring: 3 dp primary outline, 2 dp outside the control. */
        val focusRingWidth = 3.dp
        val focusRingOffset = 2.dp
    }

    /**
     * Font scale thresholds for layout changes. large = Android 200% and iOS AX2 or larger; huge = iOS AX5 territory
     * (the network chip hides its count).
     */
    object FontScale {
        const val large = 2f
        const val huge = 3f
    }
}

/** MaterialTheme.shapes from the corner tokens (M3 Expressive adds the increased sizes). */
internal val AppShapes: Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(AppTokens.Corner.extraSmall),
        small = RoundedCornerShape(AppTokens.Corner.small),
        medium = RoundedCornerShape(AppTokens.Corner.medium),
        large = RoundedCornerShape(AppTokens.Corner.large),
        extraLarge = RoundedCornerShape(AppTokens.Corner.extraLarge),
        largeIncreased = RoundedCornerShape(AppTokens.Corner.largeIncreased),
        extraLargeIncreased = RoundedCornerShape(AppTokens.Corner.extraLargeIncreased),
        extraExtraLarge = RoundedCornerShape(AppTokens.Corner.extraExtraLarge),
    )
