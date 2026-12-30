package com.yet1other.bit.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.ReducedMotionScheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.search_close_to_tab
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * One tab of the [FloatingTabBar]. [label] is the name in the bubble; [contentDescription] is what a screen reader says
 * (the name, plus the failed count for Outbox). [badge] draws at the icon's top end and is not read out: put its
 * meaning in [contentDescription].
 */
@Immutable
internal class FloatingTabItem(
    val label: String,
    val contentDescription: String,
    val motion: TabIconMotion,
    val outline: Painter?,
    val filled: Painter?,
    val badge: (@Composable BoxScope.() -> Unit)? = null,
)

/**
 * Room the floating tab bar takes above the system navigation inset, for the content under it. [room] is what a list
 * adds to its end padding so its last row can scroll above the bar (bar and gap: 72 dp, and 56 dp more for the closed
 * search field of a tab that has one; the list keeps its own 16 dp of air on top). [current] follows the bar as it
 * hides and shows ([room] or 0), for things that ride on it such as a snackbar. Both are 0 where the rail is shown
 * instead, and while a subpage covers the tab.
 */
@Immutable
internal class FloatingBarInsets(val room: Dp, val current: Dp) {
    companion object {
        val None = FloatingBarInsets(0.dp, 0.dp)
    }
}

internal val LocalFloatingBarInsets = compositionLocalOf { FloatingBarInsets.None }

/** Sizes from design N6. */
internal object FloatingTabBarDefaults {
    val SlotWidth = 72.dp
    val SlotHeight = 56.dp
    val Padding = 4.dp
    val Height = SlotHeight + Padding * 2
    val PillWidth = 64.dp
    val PillHeight = 44.dp

    /** Between the bar and the system navigation inset. */
    val BottomGap = 8.dp

    /** The bottom haze band ends this far over the bar, and 16 dp over the inset when the bar hides. */
    val BandAboveBar = 40.dp
    val BandAboveInsetHidden = 16.dp

    val HideAfterScroll = 24.dp
    const val HoldMillis = 400L

    /**
     * The bar and its gap: [FloatingBarInsets.room], and [FloatingBarInsets.current] while the bar shows. [withField]
     * adds the closed search field over the tabs; the open one is in their row.
     */
    fun room(withField: Boolean): Dp = Height + BottomGap + if (withField) BarSearchDefaults.Room else 0.dp
}

/**
 * Hides the [FloatingTabBar] on downward scroll and shows it again (design N6, "Scroll"): it hides after 24 dp of
 * downward scroll and shows on any upward scroll, at the top of the list, on tab change and when focus enters the bar.
 * A list that fits the screen never scrolls, so the bar stays. Attach [nestedScroll] above the tab content.
 * [keepVisible] (screen reader on) overrides everything. While [pinned] (search open, the bar holds the field and its
 * Close button) scrolling never hides the bar, and unpinning shows it again, so closing search over a short list that
 * cannot scroll never leaves the tabs off screen.
 */
@Stable
internal class FloatingTabBarState(private val hideAfterPx: Float) {
    private var scrolledAway by mutableStateOf(false)
    private var downward = 0f

    /** Set while a screen reader runs: the bar never hides then. */
    var keepVisible by mutableStateOf(false)

    private var pinnedState by mutableStateOf(false)

    /** Set while search is open in the bar: scrolling the results leaves the bar where it is. */
    var pinned: Boolean
        get() = pinnedState
        set(value) {
            if (pinnedState == value) return
            pinnedState = value
            show()
        }

    val visible: Boolean
        get() = keepVisible || pinnedState || !scrolledAway

    fun show() {
        downward = 0f
        scrolledAway = false
    }

    fun hide() {
        scrolledAway = true
    }

    val nestedScroll: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (pinnedState) return Offset.Zero
                when {
                    consumed.y < 0f -> {
                        downward += -consumed.y
                        if (downward >= hideAfterPx) hide()
                    }
                    consumed.y > 0f -> show()
                }
                // At the top of the list a pull down is left over: the list cannot scroll up any more.
                if (available.y > 0f) show()
                return Offset.Zero
            }
        }
}

@Composable
internal fun rememberFloatingTabBarState(): FloatingTabBarState {
    val density = LocalDensity.current
    return remember(density) { FloatingTabBarState(with(density) { FloatingTabBarDefaults.HideAfterScroll.toPx() }) }
}

/**
 * The floating tab bar (design N6, boards N1 and N2): four icons without labels float 8 dp above the system navigation
 * inset over the content, which a progressive [HazeBand] softens. Only the selected tab has a surface, a glass pill
 * whose edges move on two springs (the leading edge on fast spatial, the trailing on default spatial), so it stretches
 * toward the new tab and settles.
 *
 * - Tap: content switches at once and the new icon plays its motion ([AnimatedTabIcon]).
 * - Press: a 10 % state layer in the pill shape, the icon shrinks to 0.86 and springs back.
 * - Slide past the touch slop: the pill becomes a clearer, bigger lens that follows the finger, with the tab name in a
 *   bubble above it and a haptic tick at each tab; letting go switches to the nearest tab at once and the pill settles
 *   there.
 * - Hold 400 ms: the lens and the name appear over the held tab; letting go keeps the current tab.
 * - Hides on scroll ([FloatingTabBarState]) and while the keyboard is up, unless search is open: then it rides 8 dp
 *   above the keyboard.
 * - [search], on a tab that has it: a glass field over the tabs, which stay in the centre of the screen. Opened, it
 *   comes down into their row while the tab group folds into one Close circle holding the current tab's icon
 *   ([BarSearch]). One float runs it, on default spatial, and a back gesture runs it backwards. Under reduce motion the
 *   two states cross-fade. The field hides and shows with the bar, as one piece.
 * - [create], on Chats: the create button at the end of the field's row ([FadingCreateButton]). While its sheet is open
 *   the whole bar goes 24 dp down and fades.
 *
 * [hazeState] is the state the tab content is a `hazeSource` of; [bandColor] is the wash the band fades to and should
 * match the page behind the tab (Settings uses its surface-container page). Selecting from outside the bar (deep link,
 * Back) moves the pill without playing the icon motion.
 */
@Composable
internal fun FloatingTabBar(
    tabs: List<FloatingTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    state: FloatingTabBarState,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    bandColor: Color = MaterialTheme.colorScheme.surface,
    search: BarSearch? = null,
    create: BarCreate? = null,
) {
    val density = LocalDensity.current
    val motion = rememberAppMotion()
    val screenReader = rememberScreenReaderOn()
    LaunchedEffect(screenReader) { state.keepVisible = screenReader }
    val searchOpen = search?.open == true
    val keyboardUp = WindowInsets.ime.getBottom(density) > 0
    // Open search rides on the keyboard; otherwise the keyboard hides the bar.
    val shown = state.visible && (searchOpen || !keyboardUp)
    LaunchedEffect(searchOpen) { state.pinned = searchOpen }

    val navInset = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    val bottomInset = if (searchOpen) navInset.union(WindowInsets.ime.only(WindowInsetsSides.Bottom)) else navInset
    val navInsetPx = bottomInset.getBottom(density)

    val foldTarget by animateFloatAsState(if (searchOpen) 1f else 0f, motion.defaultSpatial())
    val backProgress = search?.backProgress ?: 0f
    val fold = { searchFold(foldTarget, backProgress, motion.reduceMotion) }
    // Reduce motion: no travel. The new state fades in over 150 ms and a back gesture only dims the field.
    val crossFade = remember { Animatable(1f) }
    var lastOpen by remember { mutableStateOf(searchOpen) }
    LaunchedEffect(searchOpen) {
        if (searchOpen != lastOpen) {
            lastOpen = searchOpen
            if (motion.reduceMotion) {
                crossFade.snapTo(0f)
                crossFade.animateTo(1f, motion.fastEffects())
            }
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchOpen) { if (!searchOpen && keyboardUp) keyboard?.hide() }
    val room = FloatingTabBarDefaults.room(withField = search?.open == false)
    val hideBy = with(density) { room.toPx() } + navInsetPx
    val hiddenOffset = remember { Animatable(0f) }
    LaunchedEffect(shown, hideBy) { hiddenOffset.animateTo(if (shown) 0f else hideBy, motion.defaultSpatial()) }
    val createRoom by animateFloatAsState(if (create != null) 1f else 0f, motion.defaultSpatial())
    val underSheet by
        animateFloatAsState(
            if (create?.sheetOpen == true) 1f else 0f,
            tween(
                if (motion.reduceMotion) ReducedMotionScheme.FastFadeMillis else UnderSheetMillis,
                easing = LinearEasing,
            ),
        )
    val bandAbove by
        animateDpAsState(
            if (shown) room + FloatingTabBarDefaults.BandAboveBar else FloatingTabBarDefaults.BandAboveInsetHidden,
            motion.defaultSpatial(),
        )

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        HazeBand(
            state = hazeState,
            edge = HazeBandEdge.Bottom,
            height = with(density) { navInsetPx.toDp() } + bandAbove,
            color = bandColor,
        )
        Box(
            Modifier.windowInsetsPadding(bottomInset)
                .padding(bottom = FloatingTabBarDefaults.BottomGap)
                .offset { IntOffset(0, hiddenOffset.value.roundToInt()) }
                .graphicsLayer {
                    alpha = crossFade.value * (1f - underSheet)
                    translationY = if (motion.reduceMotion) 0f else UnderSheetDrop.toPx() * underSheet
                }
                .padding(horizontal = AppTokens.Spacing.space200)
                .widthIn(max = BarSearchDefaults.MaxWidth)
                .fillMaxWidth()
                .height(BarSearchDefaults.Room + FloatingTabBarDefaults.Height),
        ) {
            TabBarRow(
                tabs = tabs,
                selectedIndex = selectedIndex,
                onSelect = onSelect,
                onFocusEnter = state::show,
                hazeState = hazeState,
                fold = fold,
                folded = searchOpen,
                modifier = Modifier.centeredUntilFolded(fold),
            )
            if (search != null && searchOpen) {
                Box(
                    Modifier.align(Alignment.BottomStart).height(FloatingTabBarDefaults.Height),
                    contentAlignment = Alignment.Center,
                ) {
                    BarSearchClose(
                        description = stringResource(Res.string.search_close_to_tab, tabs[selectedIndex].label),
                        onClose = search.onClose,
                    )
                }
            }
            FadingSearchField(
                search = search,
                hazeState = hazeState,
                fold = fold,
                createRoom = { createRoom },
                dim = { if (motion.reduceMotion) backProgress * ReducedBackDim else 0f },
                modifier = Modifier.onFocusChanged { if (it.hasFocus) state.show() },
            )
            FadingCreateButton(
                create = create,
                searchOpen = searchOpen,
                backProgress = backProgress,
                fold = fold,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .padding(bottom = FloatingTabBarDefaults.Height + BarSearchDefaults.Gap)
                        .onFocusChanged { if (it.hasFocus) state.show() },
            )
        }
    }
}

private const val UnderSheetMillis = 150
private val UnderSheetDrop = 24.dp

/** The search field, which fades in and out as the tabs change between those that have a search and the others. */
@Composable
private fun FadingSearchField(
    search: BarSearch?,
    hazeState: HazeState,
    fold: () -> Float,
    createRoom: () -> Float,
    dim: () -> Float,
    modifier: Modifier = Modifier,
) {
    val motion = rememberAppMotion()
    val presence by animateFloatAsState(if (search != null) 1f else 0f, motion.fastEffects())
    var last by remember { mutableStateOf(search) }
    if (search != null) last = search
    val drawn = search ?: last?.takeIf { presence > 0f }?.copy(open = false) ?: return
    BarSearchField(
        search = drawn,
        enabled = search != null,
        fold = fold,
        createRoom = createRoom,
        fieldAlpha = { presence * (1f - dim()) },
        hazeState = hazeState,
        modifier = modifier,
    )
}

/** The tab group in the middle of the bar's room at the bottom; folded ([fold] 1), at its start edge. */
private fun Modifier.centeredUntilFolded(fold: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints())
    layout(constraints.maxWidth, constraints.maxHeight) {
        val centered = (constraints.maxWidth - placeable.width) / 2f
        placeable.placeRelative(lerp(centered, 0f, fold()).roundToInt(), constraints.maxHeight - placeable.height)
    }
}

/** Under reduce motion a full back gesture dims the field to 60 %. */
private const val ReducedBackDim = 0.4f

@Composable
private fun TabBarRow(
    tabs: List<FloatingTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onFocusEnter: () -> Unit,
    hazeState: HazeState,
    fold: () -> Float,
    folded: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val motion = rememberAppMotion()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val slotPx = with(density) { FloatingTabBarDefaults.SlotWidth.toPx() }
    val pillPx = with(density) { FloatingTabBarDefaults.PillWidth.toPx() }
    val widthPx = slotPx * tabs.size
    // The pill, the press layer and the bubble run in start-relative px, like the Row; touches come in from the
    // left edge, so a right-to-left layout turns them round first.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun centerOf(index: Int) = slotPx * index + slotPx / 2f
    fun fromStart(x: Float) = fromStartEdge(x, widthPx, rtl)
    fun nearest(x: Float) = tabIndexAt(x, slotPx, tabs.size)

    val pill = remember { PillState() }
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    // The last index the bar itself picked: only those selections play the icon motion.
    var pickedHere by remember { mutableIntStateOf(-1) }
    var pressedIndex by remember { mutableIntStateOf(-1) }
    var lensIndex by remember { mutableIntStateOf(-1) }
    val bubble = remember { MutableTransitionState(false) }

    LaunchedEffect(slotPx) { pill.snapTo(centerOf(selectedIndex), pillPx) }
    LaunchedEffect(selectedIndex, slotPx) {
        // A selection from outside the bar (deep link, Back) must not replay an old pick's icon motion later.
        if (selectedIndex != pickedHere) pickedHere = -1
        if (lensIndex < 0) pill.moveTo(centerOf(selectedIndex), pillPx, motion)
    }

    fun pick(index: Int) {
        // The selection is of the last frame. A pick made since then is not in it yet, and going back from that is a
        // pick.
        val changed = index != currentSelected || (pickedHere >= 0 && pickedHere != index)
        pickedHere = index
        if (changed) currentOnSelect(index)
    }

    val gestures =
        Modifier.pointerInput(tabs.size, slotPx, rtl) {
            coroutineScope {
                // The lens on its way back to a pill. A new lens stops it, so it can't end the new gesture's state.
                var release: Job? = null
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = nearest(fromStart(down.position.x))
                    pressedIndex = start
                    var held = false
                    val hold: Job = launch {
                        delay(FloatingTabBarDefaults.HoldMillis)
                        release?.cancel()
                        held = true
                        pressedIndex = -1
                        lensIndex = start
                        bubble.targetState = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        pill.lens(centerOf(start), pillPx, motion)
                    }
                    val slide = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    hold.cancel()
                    pressedIndex = -1
                    if (slide == null) {
                        val lifted = currentEvent.changes.fastAll { !it.pressed && !it.isConsumed }
                        if (held) {
                            // A hold only shows the name: letting go keeps the current tab.
                            lensIndex = -1
                            bubble.targetState = false
                            launch { pill.release(centerOf(currentSelected), pillPx, motion) }
                        } else if (lifted) {
                            // From here the selection moves the pill, also out of a release that still runs.
                            lensIndex = -1
                            pick(start)
                        }
                        return@awaitEachGesture
                    }
                    release?.cancel()
                    val slideX = fromStart(slide.position.x)
                    lensIndex = nearest(slideX)
                    bubble.targetState = true
                    launch { pill.lens(slideX.coerceIn(centerOf(0), centerOf(tabs.lastIndex)), pillPx, motion) }
                    val lifted =
                        drag(slide.id) { change ->
                            change.consume()
                            val x = fromStart(change.position.x).coerceIn(centerOf(0), centerOf(tabs.lastIndex))
                            launch { pill.follow(x, pillPx) }
                            val over = nearest(x)
                            if (over != lensIndex) {
                                lensIndex = over
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        }
                    bubble.targetState = false
                    // The tab switches at the lift, not when the pill has settled: the next touch may come before that.
                    // A gesture taken away (a system gesture, a call) picks nothing.
                    val target = if (lifted) lensIndex else currentSelected
                    lensIndex = target
                    if (lifted) pick(target)
                    // Not in the gesture's scope: opening search ends that one and would leave the lens behind.
                    release = scope.launch {
                        // The new selection leaves the pill alone while the lens is over a tab, so nothing pulls at it
                        // twice.
                        pill.release(centerOf(target), pillPx, motion)
                        if (lensIndex == target) lensIndex = -1
                        // The selection went elsewhere meanwhile.
                        if (lensIndex < 0 && currentSelected != target)
                            pill.moveTo(centerOf(currentSelected), pillPx, motion)
                    }
                }
            }
        }

    val platformApple = isApplePlatform
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val solid = rememberReduceTransparency()
    val selectedTint = if (platformApple) colors.onSurface else colors.onSecondaryContainer
    val idleTint = colors.onSurface.copy(alpha = UnselectedIconAlpha)

    val bubbleShown = bubble.currentState || bubble.targetState
    Box(
        modifier
            // The bubble stands where the search field is, which is drawn after the tabs.
            .zIndex(if (bubbleShown) 1f else 0f)
            .width(FloatingTabBarDefaults.SlotWidth * tabs.size + FloatingTabBarDefaults.Padding * 2)
            .height(FloatingTabBarDefaults.Height)
            .padding(FloatingTabBarDefaults.Padding)
            .onFocusChanged { if (it.hasFocus) onFocusEnter() }
            .then(if (folded) Modifier else gestures),
    ) {
        GlassPill(
            pill = pill,
            fold = fold,
            folded = folded,
            pressed = pressedIndex >= 0 && pressedIndex == selectedIndex,
            hazeState = hazeState,
            apple = platformApple,
            dark = dark,
            solid = solid,
        )
        if (pressedIndex >= 0 && pressedIndex != selectedIndex) {
            PressLayer(centerOf(pressedIndex), pillPx)
        }
        // Folded, the tabs are one Close circle: the screen reader and the keyboard skip them.
        Row(if (folded) Modifier.clearAndSetSemantics {} else Modifier.selectableGroup()) {
            tabs.forEachIndexed { index, tab ->
                val lensOver = lensIndex >= 0 && lensIndex == index
                val filled = if (lensIndex >= 0) lensOver else index == selectedIndex
                TabSlot(
                    tab = tab,
                    selected = index == selectedIndex,
                    filled = filled,
                    animateIcon = pickedHere == index || lensIndex >= 0,
                    pressed = pressedIndex == index,
                    underLens = lensOver,
                    tint = if (filled) selectedTint else idleTint,
                    onPick = { pick(index) },
                    folded = folded,
                    foldLayer = {
                        val f = fold()
                        if (index == selectedIndex) {
                            // The selected icon slides into the 48 dp circle at the bar's start.
                            val towardStart = (FoldedCenter.toPx() - centerOf(index)) * f
                            translationX = if (rtl) -towardStart else towardStart
                        } else {
                            alpha = (1f - f * 2f).coerceAtLeast(0f)
                        }
                    },
                )
            }
        }
        if (bubbleShown) {
            val shownIndex = if (lensIndex >= 0) lensIndex else selectedIndex
            NameBubble(
                visibleState = bubble,
                label = tabs[shownIndex].label,
                centerX = { pill.center },
            )
        }
    }
}

private const val UnselectedIconAlpha = 0.55f

/** A touch's x, which always counts from the left edge, as px from the bar's start edge ([rtl]: the right one). */
internal fun fromStartEdge(touchX: Float, widthPx: Float, rtl: Boolean): Float = if (rtl) widthPx - touchX else touchX

/** The tab under [xFromStart] px, counted from the bar's inner start edge, [slotPx] per tab. */
internal fun tabIndexAt(xFromStart: Float, slotPx: Float, count: Int): Int =
    (xFromStart / slotPx).toInt().coerceIn(0, count - 1)

/**
 * Where the pill is: its two edges in px from the bar's inner start, and how far it has turned into the lens (0 pill, 1
 * lens). Moving right, the right edge leads on fast spatial and the left trails on default spatial.
 */
@Stable
private class PillState {
    val left = Animatable(0f)
    val right = Animatable(0f)
    val lens = Animatable(0f)
    val alpha = Animatable(1f)

    val center: Float
        get() = (left.value + right.value) / 2f

    suspend fun snapTo(center: Float, width: Float) {
        left.snapTo(center - width / 2f)
        right.snapTo(center + width / 2f)
    }

    suspend fun moveTo(center: Float, width: Float, motion: AppMotion) = coroutineScope {
        val newLeft = center - width / 2f
        val newRight = center + width / 2f
        if (motion.reduceMotion) {
            // Reduce motion: no travel, the pill cross-fades in at its new place.
            if (abs(newLeft - left.value) > 0.5f) {
                alpha.snapTo(0f)
                snapTo(center, width)
                alpha.animateTo(1f, motion.defaultEffects())
            }
            return@coroutineScope
        }
        val towardEnd = newLeft > left.value
        launch { left.animateTo(newLeft, if (towardEnd) motion.defaultSpatial() else motion.fastSpatial()) }
        launch { right.animateTo(newRight, if (towardEnd) motion.fastSpatial() else motion.defaultSpatial()) }
    }

    /** Turns into the lens over [center]. */
    suspend fun lens(center: Float, width: Float, motion: AppMotion) = coroutineScope {
        launch { lens.animateTo(1f, motion.fastSpatial()) }
        launch { left.animateTo(center - width / 2f, motion.fastSpatial()) }
        launch { right.animateTo(center + width / 2f, motion.fastSpatial()) }
    }

    /** The lens follows the finger 1:1. */
    suspend fun follow(center: Float, width: Float) {
        left.snapTo(center - width / 2f)
        right.snapTo(center + width / 2f)
    }

    /** Back to a pill over [center] on fast spatial. */
    suspend fun release(center: Float, width: Float, motion: AppMotion) = coroutineScope {
        launch { lens.animateTo(0f, motion.fastSpatial()) }
        launch { left.animateTo(center - width / 2f, motion.fastSpatial()) }
        launch { right.animateTo(center + width / 2f, motion.fastSpatial()) }.join()
    }
}

/**
 * The selected tab's glass pill, 64 x 44 dp, and the lens it becomes while sliding (design N1, "Selected pill" and
 * "Slide"). Android tints it secondary-container 62 %, iOS on-surface 9 %; as a lens it is clearer (30 %, iOS 4 %),
 * 1.16 x 1.24 bigger, with a brighter rim, a second gloss and a deeper shadow. Its own blur is 16 dp with saturation
 * 1.8; with no blur (or Reduce Transparency, [solid]) it is a solid pill.
 *
 * Folded it is the Close circle beside the open search field, and with [fold] it takes on the field's surface and rim
 * ([glassSurface]): it stands over the list, where the thin tint of a tab lets names and avatars through.
 */
@Composable
private fun GlassPill(
    pill: PillState,
    fold: () -> Float,
    folded: Boolean,
    pressed: Boolean,
    hazeState: HazeState,
    apple: Boolean,
    dark: Boolean,
    solid: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val base = if (apple) colors.onSurface else colors.secondaryContainer
    val restAlpha = if (apple) 0.09f else 0.62f
    val lensAlpha = if (apple) 0.04f else 0.30f
    val solidColor = if (apple) colors.surfaceContainerHighest else colors.secondaryContainer
    // Not at the top of the file: graphics objects need a running Compose, which a plain test of this file lacks.
    val saturation = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.8f) }) }
    // At once and not with the fold: a blur of another radius per frame is dear, and the tint covers the step.
    val blur = if (folded) OwnGlassBlur else PillBlur
    val style =
        remember(colors.surface, solidColor, blur) {
            HazeBlurStyle {
                blurRadius(blur)
                noiseFactor(0f)
                backgroundColor(colors.surface)
                colorEffects(listOf(HazeColorEffect.colorFilter(saturation)))
                fallbackColorEffect(HazeColorEffect.tint(solidColor))
            }
        }
    val stateLayer = colors.onSurface.copy(alpha = AppTokens.Opacity.pressed)
    val foldedTint = if (solid) colors.surfaceContainerHigh else ownGlassTint(colors)
    val foldedRim = glassRim(colors, dark)
    val highlight = if (dark) 0.20f else 0.50f
    val shadowRest = if (dark) 0.55f else 0.20f
    val pillTop = (FloatingTabBarDefaults.SlotHeight - FloatingTabBarDefaults.PillHeight) / 2

    Box(
        Modifier.layout { measurable, _ ->
                // Folded (search open), the pill is the 48 dp circle at the bar's start. Edges count from the start,
                // so the pill is placed relative: mirrored in a right-to-left layout.
                val f = fold()
                val left = lerp(pill.left.value, -FloatingTabBarDefaults.Padding.toPx(), f)
                val right = lerp(pill.right.value, FoldedRight.toPx(), f)
                val width = (right - left).roundToInt().coerceAtLeast(0)
                val height = lerp(FloatingTabBarDefaults.PillHeight.toPx(), FoldedSize.toPx(), f).roundToInt()
                val top = lerp(pillTop.toPx(), FoldedTop.toPx(), f).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.placeRelative(left.roundToInt(), top) }
            }
            .graphicsLayer {
                val t = pill.lens.value
                scaleX = lerp(1f, LensScaleX, t)
                scaleY = lerp(1f, LensScaleY, t)
                alpha = pill.alpha.value
            }
            .dropShadow(CircleShape) {
                val t = pill.lens.value
                radius = lerp(18.dp.toPx(), 28.dp.toPx(), t)
                offset = Offset(0f, lerp(6.dp.toPx(), 12.dp.toPx(), t))
                color = Color.Black.copy(alpha = lerp(shadowRest, 0.28f, t))
            }
            .dropShadow(CircleShape) {
                radius = 2.dp.toPx()
                offset = Offset(0f, 1.dp.toPx())
                color = Color.Black.copy(alpha = 0.08f * (1f - pill.lens.value))
            }
            .clip(CircleShape)
            .then(
                if (solid) Modifier.background(solidColor)
                else Modifier.hazeBlur(HazeInput.Sources(hazeState), style = style),
            )
            .drawWithContent {
                drawContent()
                val t = pill.lens.value
                val f = fold().coerceIn(0f, 1f)
                val radius = CornerRadius(size.height / 2f)
                if (!solid) drawRect(base.copy(alpha = lerp(restAlpha, lensAlpha, t) * (1f - f)))
                if (f > 0f) drawRect(foldedTint, alpha = f)
                if (pressed) drawRect(stateLayer)
                // Radial gloss from the top left, and a second one at the bottom right as a lens.
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.42f * highlight / 0.5f * (1f - f)), Color.Transparent),
                        center = Offset(size.width * 0.2f, 0f),
                        radius = size.width * 0.6f,
                    ),
                )
                if (t > 0f) {
                    drawRect(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.30f * t), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height),
                            radius = size.width * 0.5f,
                        ),
                    )
                }
                // 1 dp inner top line.
                val line = 1.dp.toPx()
                drawRoundRect(
                    brush =
                        Brush.verticalGradient(
                            // Light from above; in the light theme it would wipe the circle's rim out.
                            0f to Color.White.copy(alpha = if (dark) highlight else highlight * (1f - f)),
                            0.35f to Color.Transparent,
                        ),
                    topLeft = Offset(line / 2f, line / 2f),
                    size = androidx.compose.ui.geometry.Size(size.width - line, size.height - line),
                    cornerRadius = radius,
                    style = Stroke(line),
                )
                // Rim: 0.5 dp white 30 %, 1 dp white 62 % as a lens, the search field's as its circle.
                val rim = lerp(0.5.dp.toPx(), 1.dp.toPx(), maxOf(t, f))
                drawRoundRect(
                    color = lerp(Color.White.copy(alpha = lerp(0.30f, 0.62f, t)), foldedRim, f),
                    topLeft = Offset(rim / 2f, rim / 2f),
                    size = androidx.compose.ui.geometry.Size(size.width - rim, size.height - rim),
                    cornerRadius = radius,
                    style = Stroke(rim),
                )
            },
    )
}

/** The press state layer over a tab that is not the selected one: 10 % in the pill shape. */
@Composable
private fun PressLayer(centerPx: Float, pillPx: Float) {
    val pillTop = (FloatingTabBarDefaults.SlotHeight - FloatingTabBarDefaults.PillHeight) / 2
    Box(
        Modifier.offset { IntOffset((centerPx - pillPx / 2f).roundToInt(), pillTop.roundToPx()) }
            .size(FloatingTabBarDefaults.PillWidth, FloatingTabBarDefaults.PillHeight)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = AppTokens.Opacity.pressed)),
    )
}

private val PillBlur = 16.dp

// The folded pill in the tab group's inner coordinates (4 dp padding): a 48 dp circle at the bar's left end.
private val FoldedSize = BarSearchDefaults.Circle
private val FoldedTop = (FloatingTabBarDefaults.Height - BarSearchDefaults.Circle) / 2 - FloatingTabBarDefaults.Padding
private val FoldedRight = BarSearchDefaults.Circle - FloatingTabBarDefaults.Padding
private val FoldedCenter = BarSearchDefaults.Circle / 2 - FloatingTabBarDefaults.Padding
private const val LensScaleX = 1.16f
private const val LensScaleY = 1.24f
private const val PressedIconScale = 0.86f
private const val LensIconScale = 1.14f

/**
 * One 72 x 56 dp slot. Touch goes through the bar's gesture handler; here are the parts a keyboard and a screen reader
 * use: a tab role, the selected state, the name (and failed count) as the description, Enter or Space to select, and a
 * 3 dp primary focus ring in the pill shape.
 */
@Composable
private fun TabSlot(
    tab: FloatingTabItem,
    selected: Boolean,
    filled: Boolean,
    animateIcon: Boolean,
    pressed: Boolean,
    underLens: Boolean,
    tint: Color,
    onPick: () -> Unit,
    folded: Boolean,
    foldLayer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit,
) {
    val motion = rememberAppMotion()
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val iconTint by animateColorAsState(tint, motion.fastEffects())
    val scale by
        animateFloatAsState(
            when {
                pressed -> PressedIconScale
                underLens -> LensIconScale
                else -> 1f
            },
            motion.fastSpatial(),
        )
    Box(
        Modifier.size(FloatingTabBarDefaults.SlotWidth, FloatingTabBarDefaults.SlotHeight)
            .clearAndSetSemantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = tab.contentDescription
                onClick {
                    onPick()
                    true
                }
            }
            .onKeyEvent { event ->
                val activate = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                if (activate && event.type == KeyEventType.KeyUp) {
                    onPick()
                    true
                } else {
                    false
                }
            }
            .focusable(enabled = !folded, interactionSource = interactions)
            .graphicsLayer(foldLayer),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(FloatingTabBarDefaults.PillWidth, FloatingTabBarDefaults.PillHeight)
                .focusRing(focused, CircleShape, MaterialTheme.colorScheme.primary, offset = 0.dp),
        )
        BadgedBox(badge = { tab.badge?.invoke(this) }) {
            AnimatedTabIcon(
                motion = tab.motion,
                outline = tab.outline,
                filled = tab.filled,
                selected = filled,
                tint = iconTint,
                animate = animateIcon,
                extraScale = scale,
            )
        }
    }
}

/**
 * The tab name above the lens (design N1, "Name bubble"): title small on inverse surface, 32 dp tall, 10 dp above the
 * lens and moving with it, but never closer than 8 dp to the window's sides. In: scale 0.85 to 1 and a 6 dp rise on
 * fast spatial; out: a 100 ms fade. Screen readers skip it: the tab already says its name.
 */
@Composable
private fun NameBubble(visibleState: MutableTransitionState<Boolean>, label: String, centerX: () -> Float) {
    val motion = rememberAppMotion()
    val density = LocalDensity.current
    val pillTop = (FloatingTabBarDefaults.SlotHeight - FloatingTabBarDefaults.PillHeight) / 2
    // The lens grows 1.24 x about its centre, so its top rises by 12 % of the pill height.
    val lensTop = pillTop - FloatingTabBarDefaults.PillHeight * ((LensScaleY - 1f) / 2f)
    val riseBy = with(density) { 6.dp.roundToPx() }
    AnimatedVisibility(
        visibleState = visibleState,
        enter =
            if (motion.reduceMotion) {
                fadeIn(motion.fastEffects())
            } else {
                scaleIn(motion.fastSpatial(), initialScale = 0.85f) +
                    slideInVertically(motion.fastSpatial()) { riseBy } +
                    fadeIn(motion.fastEffects())
            },
        exit = fadeOut(tween(BubbleFadeOutMillis)),
        modifier =
            Modifier.clearAndSetSemantics {}
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(0, 0) {
                        val center = if (layoutDirection == LayoutDirection.Rtl) -centerX() else centerX()
                        val here = coordinates
                        val x =
                            if (here == null) {
                                center - placeable.width / 2f
                            } else {
                                bubbleLeft(
                                    center = center,
                                    width = placeable.width,
                                    origin = here.positionInRoot().x,
                                    windowWidth = here.findRootCoordinates().size.width,
                                    margin = AppTokens.Spacing.space100.toPx(),
                                )
                            }
                        val y = (lensTop - 10.dp).roundToPx() - placeable.height
                        placeable.place(x.roundToInt(), y)
                    }
                },
    ) {
        Box(
            Modifier.heightIn(min = 32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.inverseSurface)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                maxLines = 1,
            )
        }
    }
}

private const val BubbleFadeOutMillis = 100

/**
 * The left edge of a bubble [width] px wide over [center], moved inwards where it would come closer than [margin] to a
 * side of the window. [center] and the result count from [origin], a place in the window. A bubble too wide for the
 * window keeps its left side in it.
 */
internal fun bubbleLeft(center: Float, width: Int, origin: Float, windowWidth: Int, margin: Float): Float {
    val left = origin + center - width / 2f
    return left.coerceAtMost(windowWidth - margin - width).coerceAtLeast(margin) - origin
}

/**
 * How far the search field is open (1) or folded back into the tabs (0): the open animation times what is left of a
 * back gesture. A finished gesture keeps its progress while [foldTarget] falls, so the fold only shrinks.
 */
internal fun searchFold(foldTarget: Float, backProgress: Float, reduceMotion: Boolean): Float =
    if (reduceMotion) foldTarget else foldTarget * (1f - backProgress)
