package com.yet1other.bit.ui.screens.call.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.call.group.GroupCallComponent
import com.yet1other.bit.feature.call.live.main.LiveCallComponent
import com.yet1other.bit.feature.call.live.person.LivePersonComponent
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent
import com.yet1other.bit.feature.root.main.RootComponent.CallChild
import com.yet1other.bit.ui.common.refuseTouches
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.call.component.CallStripDefaults
import com.yet1other.bit.ui.screens.call.group.GroupCallFace
import com.yet1other.bit.ui.screens.call.live.LiveCallFace
import com.yet1other.bit.ui.screens.call.live.LivePersonSheet
import com.yet1other.bit.ui.screens.call.main.PrivateCallFace
import com.yet1other.bit.ui.screens.call.question.CallQuestionSheet
import com.yet1other.bit.ui.screens.call.start.StartCallSheet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The call over the [app]: its page, or a strip on top and a tile that floats while the user is somewhere else. The
 * page shrinks to the corner of the tile and grows out of it.
 *
 * Sheets, dialogs and menus are windows of their own over this one, so nothing drawn here can cover them. That is why
 * the [app] is not there at all while the page covers it; the caller keeps what it would save over a rotation.
 */
@Composable
internal fun CallOverlay(call: CallChild?, app: @Composable () -> Unit) {
    // The last call stays for as long as it takes to leave the screen.
    var shown by remember { mutableStateOf(call) }
    if (call != null && call !== shown) shown = call
    val face = shown?.let { key(it) { callFace(it) } }
    val isOpen = call != null && face != null && face.isOpen
    val isMinimized = call != null && face != null && !face.isOpen
    val page = rememberCallPageMotion(shown, isOpen, leaves = call == null)
    val strip = remember { MutableTransitionState(false) }
    strip.targetState = isMinimized
    LaunchedEffect(call == null) {
        if (call == null) {
            snapshotFlow { page.isShown || strip.currentState || !strip.isIdle }.first { !it }
            shown = null
        }
    }

    UnderStrip(strip = { if (face != null) StripSlot(strip) { face.Strip() } }) { if (!page.covers) app() }
    if (face != null) {
        if (isMinimized && face.hasTile) {
            face.Tile(
                top = CallStripDefaults.Height + BelowTopBar,
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
        if (page.isShown) {
            face.Page(
                Modifier.graphicsLayer { with(page) { draw() } }
                    .then(if (call == null) Modifier.refuseTouches() else Modifier),
            )
        }
    }
    CallSheets(call)
}

/** Null for the moment until the call is read. */
@Composable
private fun callFace(call: CallChild): CallFace? =
    when (call) {
        is CallChild.Private ->
            call.component.model
                .subscribeAsState()
                .value
                .takeIf { it.call != null }
                ?.let {
                    PrivateCallFace(call.component, it)
                }
        is CallChild.Group ->
            call.component.model
                .subscribeAsState()
                .value
                .takeIf { it.call != null }
                ?.let {
                    GroupCallFace(call.component, it)
                }
        is CallChild.Live ->
            call.component.model
                .subscribeAsState()
                .value
                .takeIf { it.call != null }
                ?.let {
                    LiveCallFace(call.component, it)
                }
    }

/**
 * The [app], moved down by the height of the [strip]. The strip stands below the system's bar, which keeps the colour
 * its icons are made for; the app keeps its own room for that bar, and the strip covers it.
 */
@Composable
private fun UnderStrip(strip: @Composable () -> Unit, app: @Composable () -> Unit) {
    val systemBar = WindowInsets.statusBars
    Layout(
        contents = listOf(app, strip),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    ) { (apps, strips), constraints ->
        val stripOnes = strips.map { it.measure(constraints.copyMaxDimensions().copy(minWidth = constraints.maxWidth)) }
        val height = stripOnes.maxOfOrNull { it.height } ?: 0
        val appOnes = apps.map {
            it.measure(Constraints.fixed(constraints.maxWidth, (constraints.maxHeight - height).coerceAtLeast(0)))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            appOnes.forEach { it.place(0, height) }
            stripOnes.forEach { it.place(0, systemBar.getTop(this@Layout)) }
        }
    }
}

@Composable
private fun StripSlot(state: MutableTransitionState<Boolean>, content: @Composable () -> Unit) {
    val motion = rememberAppMotion()
    AnimatedVisibility(
        visibleState = state,
        enter = expandVertically(motion.fastSpatial(), expandFrom = Alignment.Bottom) + motion.fadeEnter(),
        exit = shrinkVertically(motion.fastSpatial(), shrinkTowards = Alignment.Bottom) + motion.fadeExit(),
    ) {
        content()
    }
}

/** Below the top bar of the app, so the tile does not stand on its buttons. */
private val BelowTopBar = 72.dp

@Composable
private fun CallSheets(call: CallChild?) {
    var question: CallQuestionComponent? = null
    var start: StartCallComponent? = null
    var person: LivePersonComponent? = null
    when (call) {
        is CallChild.Private ->
            when (val sheet = key(call) { call.component.sheetSlot.subscribeAsState().value.child?.instance }) {
                is CallComponent.Sheet.Question -> question = sheet.component
                is CallComponent.Sheet.Start -> start = sheet.component
                null -> Unit
            }
        is CallChild.Group ->
            when (val sheet = key(call) { call.component.sheetSlot.subscribeAsState().value.child?.instance }) {
                is GroupCallComponent.Sheet.Question -> question = sheet.component
                is GroupCallComponent.Sheet.Start -> start = sheet.component
                null -> Unit
            }
        is CallChild.Live ->
            when (val sheet = key(call) { call.component.sheetSlot.subscribeAsState().value.child?.instance }) {
                is LiveCallComponent.Sheet.Question -> question = sheet.component
                is LiveCallComponent.Sheet.Start -> start = sheet.component
                is LiveCallComponent.Sheet.Person -> person = sheet.component
                is LiveCallComponent.Sheet.Block -> BlockPeerDialog(sheet.component)
                null -> Unit
            }
        null -> Unit
    }
    CallQuestionSheet(question)
    StartCallSheet(start)
    LivePersonSheet(person)
}
