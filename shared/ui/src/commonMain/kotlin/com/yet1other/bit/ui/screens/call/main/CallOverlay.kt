package com.yet1other.bit.ui.screens.call.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_strip_label
import com.yet1other.bit.resources.call_strip_weak
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.ui.common.refuseTouches
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.call.component.CallStrip
import com.yet1other.bit.ui.screens.call.component.CallStripDefaults
import com.yet1other.bit.ui.screens.call.component.CallTile
import com.yet1other.bit.ui.screens.call.question.CallQuestionSheet
import com.yet1other.bit.ui.screens.call.start.StartCallSheet
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The call over the [app]: its page, or a strip on top and a tile that floats while the user is somewhere else. The
 * page shrinks to the corner of the tile and grows out of it.
 *
 * Sheets, dialogs and menus are windows of their own over this one, so nothing drawn here can cover them. That is why
 * the [app] is not there at all while the page covers it; the caller keeps what it would save over a rotation.
 */
@Composable
internal fun CallOverlay(call: CallComponent?, app: @Composable () -> Unit) {
    // The last call stays for as long as it takes to leave the screen.
    var shown by remember { mutableStateOf(call) }
    if (call != null && call !== shown) shown = call
    val component = shown
    val model = component?.let { key(it) { it.model.subscribeAsState().value } }
    val isOpen = call != null && model?.call != null && model.isOpen
    val isMinimized = call != null && model?.call != null && !model.isOpen
    val page = rememberCallPageMotion(component, isOpen, leaves = call == null)
    val strip = remember { MutableTransitionState(false) }
    strip.targetState = isMinimized
    LaunchedEffect(call == null) {
        if (call == null) {
            snapshotFlow { page.isShown || strip.currentState || !strip.isIdle }.first { !it }
            shown = null
        }
    }

    UnderStrip(strip = { if (component != null && model != null) StripSlot(strip) { Strip(component, model) } }) {
        if (!page.covers) app()
    }
    if (component != null && model != null) {
        if (isMinimized && model.hasTile) Tile(component, model)
        if (page.isShown) {
            CallPage(
                component,
                model,
                Modifier.graphicsLayer { with(page) { draw() } }
                    .then(if (call == null) Modifier.refuseTouches() else Modifier),
            )
        }
    }
    CallSheets(call)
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

@Composable
private fun Strip(component: CallComponent, model: Model) {
    val call = model.call ?: return
    val weak = (call.stage as? CallStage.Talking)?.weak == true
    val name = callName(model)
    val status = callStatus(call.stage, model.seconds)
    CallStrip(
        text = if (weak) stringResource(Res.string.call_strip_weak, name) else name,
        status = status,
        description = stringResource(Res.string.call_strip_label, name, status),
        weak = weak,
        muted = call.muted,
        onClick = component::onOpenClicked,
        onMuteClicked = if (call.stage.runs) component::onMuteClicked else null,
        onEndClicked = if (call.stage is CallStage.Over) null else component::onHangUpClicked,
    )
}

@Composable
private fun Tile(component: CallComponent, model: Model) {
    val call = model.call ?: return
    val status = callStatus(call.stage, model.seconds)
    CallTile(
        description = stringResource(Res.string.call_strip_label, callName(model), status),
        onClick = component::onOpenClicked,
        onDropped = component::onTileDropped,
        top = CallStripDefaults.Height + BelowTopBar,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        CallAvatar(model, AppTokens.Spacing.space700)
        Row(
            horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (call.stage.runs) {
                Icon(
                    painterResource(if (call.muted) Res.drawable.ic_mic_off else Res.drawable.ic_mic),
                    contentDescription = null,
                    modifier = Modifier.size(AppTokens.Size.iconSmall),
                )
            }
            Text(status, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Below the top bar of the app, so the tile does not stand on its buttons. */
private val BelowTopBar = 72.dp

@Composable
private fun CallSheets(call: CallComponent?) {
    val sheet = call?.let { key(it) { it.sheetSlot.subscribeAsState().value.child?.instance } }
    CallQuestionSheet((sheet as? CallComponent.Sheet.Question)?.component)
    StartCallSheet((sheet as? CallComponent.Sheet.Start)?.component)
}
