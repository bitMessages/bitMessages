package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.util.lerp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_create
import com.yet1other.bit.resources.ic_add
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The create button of the [FloatingTabBar] on Chats, in the row of the closed search field. [sheetOpen]: its sheet
 * covers the bar, which leaves the screen meanwhile.
 */
@Immutable internal data class BarCreate(val sheetOpen: Boolean, val onClick: () -> Unit)

/**
 * The plus, "New message or new group": pressed it shrinks to 90 %, and it turns by 90 degrees while its sheet is open.
 * Closing the sheet gives the focus back to it. Under reduce motion only the press tint shows.
 */
@Composable
internal fun CreateButton(sheetOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed && !motion.reduceMotion) PressedSize else 1f, motion.fastSpatial())
    val turn by animateFloatAsState(if (sheetOpen && !motion.reduceMotion) SheetTurn else 0f, motion.fastSpatial())
    val focus = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(sheetOpen) }
    LaunchedEffect(sheetOpen) {
        if (wasOpen && !sheetOpen) focus.requestFocus()
        wasOpen = sheetOpen
    }
    val label = stringResource(Res.string.home_create)
    Box(
        modifier
            .size(BarSearchDefaults.Circle)
            .graphicsLayer {
                scaleX = size
                scaleY = size
            }
            .focusRing(focused, CircleShape, colors.primary)
            .barShadow(CircleShape)
            .background(colors.primary, CircleShape)
            .focusRequester(focus)
            .clickable(
                interactionSource = interactions,
                indication = ripple(bounded = false, radius = BarSearchDefaults.Circle / 2, color = colors.onPrimary),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_add),
            contentDescription = null,
            tint = colors.onPrimary,
            modifier = Modifier.size(AppTokens.Size.icon).graphicsLayer { rotationZ = turn },
        )
    }
}

private const val PressedSize = 0.9f
private const val SheetTurn = 90f

/**
 * The [CreateButton] as the bar shows it. It leaves at once, before the field that opens takes its place, and comes
 * back once the field gave that place back; a back gesture on the open search ([backProgress]) brings it along with the
 * field ([fold]). [create] is null where there is none: on the other tabs, while chats are selected and while the wipe
 * counts down.
 */
@Composable
internal fun FadingCreateButton(
    create: BarCreate?,
    searchOpen: Boolean,
    backProgress: Float,
    fold: () -> Float,
    modifier: Modifier = Modifier,
) {
    val motion = rememberAppMotion()
    val shown = create != null && !searchOpen
    val alpha = remember { Animatable(if (shown) 1f else 0f) }
    val size = remember { Animatable(if (shown) 1f else 0f) }
    var searchWasOpen by remember { mutableStateOf(searchOpen) }
    // A cancelled gesture leaves the fold at 1, so the button stays away.
    var byHand by remember { mutableStateOf(false) }
    if (backProgress > 0f) byHand = true
    LaunchedEffect(shown) {
        val afterSearch = searchWasOpen && !searchOpen
        searchWasOpen = searchOpen
        if (searchOpen) byHand = false
        if (motion.reduceMotion && (afterSearch || searchOpen)) {
            // The whole bar cross-fades.
            alpha.snapTo(if (shown) 1f else 0f)
            size.snapTo(if (shown) 1f else 0f)
            return@LaunchedEffect
        }
        if (shown && afterSearch) delay(AfterFieldMillis)
        launch { alpha.animateTo(if (shown) 1f else 0f, tween(FadeMillis, easing = LinearEasing)) }
        if (shown) size.animateTo(1f, motion.fastSpatial()) else size.animateTo(0f, tween(FadeMillis))
    }
    var last by remember { mutableStateOf(create) }
    if (create != null) last = create
    val there = rememberUpdatedState(create != null)
    val folded = rememberUpdatedState(fold)
    fun hand() = if (byHand && there.value) ((HandFrom - folded.value()) / HandFrom).coerceIn(0f, 1f) else 0f
    val drawn = last ?: return
    val visible by remember { derivedStateOf { maxOf(alpha.value, hand()) > 0f } }
    if (!visible) return
    CreateButton(
        sheetOpen = drawn.sheetOpen,
        onClick = { if (shown) drawn.onClick() },
        modifier =
            modifier.graphicsLayer {
                this.alpha = maxOf(alpha.value, hand())
                val scale = if (motion.reduceMotion) 1f else lerp(GoneSize, 1f, maxOf(size.value, hand()))
                scaleX = scale
                scaleY = scale
            },
    )
}

private const val GoneSize = 0.6f
private const val FadeMillis = 150
private const val AfterFieldMillis = 200L

/** From here on a gesture that folds the field shows the button. */
private const val HandFrom = 0.4f
