/*
 * Copyright 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modified for BitMessage, 2026: adapted from NavigationSuiteScaffold.kt in Compose Multiplatform
 * org.jetbrains.compose.material3:material3-adaptive-navigation-suite 1.13.0 (on Android it resolves to
 * androidx.compose.material3:material3-adaptive-navigation-suite 1.5.0). Kept: the scaffold layout
 * (rail beside the content, slid out when the state is Hidden) and the window inset consumption, which
 * are private there. Changed: the bottom bar is the app's FloatingTabBar, drawn over the content instead
 * of beside it, the window maps to three navigation types (design N6), and under reduce motion the navigation
 * hides and shows at once instead of on the spring.
 */

package com.yet1other.bit.ui.common

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.material3.Surface
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuite
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteColors
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.util.fastFirst
import com.yet1other.bit.resources.LocalReduceMotion

/** The navigation the window gets (design N6, "Type mapping"). */
internal enum class AppNavigationType {
    /** Compact width: the app's [FloatingTabBar] over the content. */
    FloatingBar,

    /** Medium width, or a compact height: Material's collapsed wide rail, icons with labels. */
    RailCollapsed,

    /** 1200 dp and wider: Material's expanded wide rail. */
    RailExpanded;

    val isRail: Boolean
        get() = this != FloatingBar

    val suiteType: NavigationSuiteType
        get() =
            when (this) {
                FloatingBar -> NavigationSuiteType.None
                RailCollapsed -> NavigationSuiteType.WideNavigationRailCollapsed
                RailExpanded -> NavigationSuiteType.WideNavigationRailExpanded
            }
}

/**
 * Maps Material's suggestion to [AppNavigationType]: its compact bar becomes the floating bar, its medium bar
 * (landscape phones, tabletop) the collapsed rail, and from 1200 dp the rail expands.
 */
@Composable
internal fun rememberAppNavigationType(): AppNavigationType {
    val info = currentWindowAdaptiveInfoV2()
    val wide = info.windowSizeClass.isWidthAtLeastBreakpoint(ExpandedRailMinWidthDp)
    return when (NavigationSuiteScaffoldDefaults.navigationSuiteType(info)) {
        NavigationSuiteType.ShortNavigationBarCompact -> AppNavigationType.FloatingBar
        NavigationSuiteType.ShortNavigationBarMedium -> AppNavigationType.RailCollapsed
        else -> if (wide) AppNavigationType.RailExpanded else AppNavigationType.RailCollapsed
    }
}

private const val ExpandedRailMinWidthDp = 1200

/**
 * The app's navigation suite scaffold (design N6): on a compact window [floatingBar] (the [FloatingTabBar]) floats over
 * the full-size [content]; on wider windows Material's wide rail with [railItems] (typically `NavigationSuiteItem`s)
 * and [railHeader] (the New chat button) sits beside it. [state] hides either one, for screens that cover the
 * navigation: the rail slides out to the start, the floating bar drops below the screen edge. The content pads itself
 * for the floating bar ([LocalFloatingBarInsets]); for the rail the start insets are consumed here, as in Material's
 * scaffold.
 */
@Composable
internal fun AppNavigationSuiteScaffold(
    type: AppNavigationType,
    railItems: @Composable () -> Unit,
    floatingBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    state: NavigationSuiteScaffoldState = rememberNavigationSuiteScaffoldState(),
    railHeader: @Composable () -> Unit = {},
    railColors: NavigationSuiteColors = NavigationSuiteDefaults.colors(),
    railVerticalArrangement: Arrangement.Vertical = NavigationSuiteDefaults.verticalArrangement,
    containerColor: Color = NavigationSuiteScaffoldDefaults.containerColor,
    contentColor: Color = NavigationSuiteScaffoldDefaults.contentColor,
    content: @Composable () -> Unit,
) {
    Surface(modifier = modifier, color = containerColor, contentColor = contentColor) {
        AppNavigationSuiteScaffoldLayout(
            type = type,
            state = state,
            navigation = {
                if (type.isRail) {
                    NavigationSuite(
                        navigationSuiteType = type.suiteType,
                        colors = railColors,
                        verticalArrangement = railVerticalArrangement,
                        primaryActionContent = railHeader,
                        content = railItems,
                    )
                } else {
                    floatingBar()
                }
            },
            content = {
                Box(Modifier.consumeRailInsets(type, state)) { content() }
            },
        )
    }
}

/**
 * Lays out the navigation and the content. Rail: beside the content, which shrinks by the rail's width (times the show
 * progress). Floating bar: over the content at the bottom; hidden, it moves down by its own height.
 */
@Composable
private fun AppNavigationSuiteScaffoldLayout(
    type: AppNavigationType,
    state: NavigationSuiteScaffoldState,
    navigation: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val animationProgress by
        animateFloatAsState(
            targetValue = if (state.currentValue == NavigationSuiteScaffoldValue.Hidden) 0f else 1f,
            animationSpec = navigationShowSpec(LocalReduceMotion.current),
        )

    Layout({
        // Wrap the navigation and content composables each in a Box to not propagate the parent's (Surface)
        // min constraints to its children (see b/312664933).
        Box(Modifier.layoutId(NavigationLayoutIdTag)) { navigation() }
        Box(Modifier.layoutId(ContentLayoutIdTag)) { content() }
    }) { measurables, constraints ->
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val navigationPlaceable =
            measurables.fastFirst { it.layoutId == NavigationLayoutIdTag }.measure(looseConstraints)
        val layoutHeight = constraints.maxHeight
        val layoutWidth = constraints.maxWidth
        val contentMeasurable = measurables.fastFirst { it.layoutId == ContentLayoutIdTag }

        if (type.isRail) {
            val railWidth = (navigationPlaceable.width * animationProgress).toInt()
            val contentPlaceable =
                contentMeasurable.measure(
                    constraints.copy(minWidth = layoutWidth - railWidth, maxWidth = layoutWidth - railWidth),
                )
            layout(layoutWidth, layoutHeight) {
                // Place the rail at the start of the screen, and the content beside it.
                navigationPlaceable.placeRelative(
                    (0 - (navigationPlaceable.width * (1f - animationProgress))).toInt(),
                    0,
                )
                contentPlaceable.placeRelative(railWidth, 0)
            }
        } else {
            val contentPlaceable =
                contentMeasurable.measure(
                    constraints.copy(
                        minWidth = layoutWidth,
                        maxWidth = layoutWidth,
                        minHeight = layoutHeight,
                        maxHeight = layoutHeight,
                    ),
                )
            layout(layoutWidth, layoutHeight) {
                contentPlaceable.placeRelative(0, 0)
                // The floating bar sits over the content at the bottom; hidden, below the screen edge.
                navigationPlaceable.placeRelative(
                    (layoutWidth - navigationPlaceable.width) / 2,
                    layoutHeight - (navigationPlaceable.height * animationProgress).toInt(),
                )
            }
        }
    }
}

/** The rail takes the start insets (cutouts, side navigation bar); the floating bar takes none. */
@Composable
private fun Modifier.consumeRailInsets(type: AppNavigationType, state: NavigationSuiteScaffoldState): Modifier =
    consumeWindowInsets(
        if (!type.isRail || (state.currentValue == NavigationSuiteScaffoldValue.Hidden && !state.isAnimating)) {
            NoWindowInsets
        } else {
            WideNavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start)
        },
    )

private const val SpringDefaultSpatialDamping = 0.9f
private const val SpringDefaultSpatialStiffness = 700.0f
private const val NavigationLayoutIdTag = "navigation"
private const val ContentLayoutIdTag = "content"
private val NoWindowInsets = WindowInsets(0, 0, 0, 0)
private val ShowSpring: SpringSpec<Float> =
    spring(dampingRatio = SpringDefaultSpatialDamping, stiffness = SpringDefaultSpatialStiffness)

/** How the rail or the floating bar hides and shows: Material's spring, or at once under reduce motion. */
internal fun navigationShowSpec(reduceMotion: Boolean): AnimationSpec<Float> = if (reduceMotion) snap() else ShowSpring
