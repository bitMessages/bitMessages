package com.yet1other.bit.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_outbox
import com.yet1other.bit.resources.ic_outbox_filled
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_person_filled
import com.yet1other.bit.resources.ic_settings
import com.yet1other.bit.resources.ic_settings_filled
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/**
 * How a tab's icon moves when the tab becomes selected (design N2, "Tab icons"). Each tab has its own small gesture on
 * top of the shared outline-to-filled change.
 */
internal enum class TabIconMotion {
    /** Two bubbles: the big one tips back (-12 deg to 0) and grows from 0.86, the small reply pops in 80 ms later. */
    Chats,

    /** The person grows from 0.88 with a small upward kick from the feet. */
    People,

    /** The tray drops back from 3 dp with an upward kick and grows from 0.9; it fills bottom up. */
    Outbox,

    /** The gear grows from 0.9 and turns half a turn. */
    Settings,
}

/**
 * The tab icon of the floating tab bar and the rail (design N2). Unselected it is the outlined glyph, selected the
 * filled one; the fill grows out from the icon (bottom up for Outbox) on the expressive fast effects spec while the
 * glyph plays its [motion]. Nothing moves on first composition, on a re-tap of the selected tab, or when the selection
 * comes from a deep link or Back: [animate] is false for those. Under reduce motion the spatial parts snap and only the
 * fill fades (100 ms).
 *
 * [extraScale] lets the floating bar enlarge the icon under its sliding lens (1.14) without touching the motion. The
 * icon has no content description: the tab item carries the label.
 */
@Composable
internal fun AnimatedTabIcon(
    motion: TabIconMotion,
    outline: Painter?,
    filled: Painter?,
    selected: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    extraScale: Float = 1f,
    size: Dp = AppTokens.Size.icon,
) {
    val appMotion = rememberAppMotion()
    val state = remember { TabIconAnimation(if (selected) 1f else 0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(selected) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        if (!animate) {
            state.snapTo(selected)
        } else if (selected) {
            state.playSelect(motion, appMotion)
        } else {
            state.playDeselect(appMotion)
        }
    }

    val origin =
        when (motion) {
            TabIconMotion.Chats -> TransformOrigin(0.22f, 0.88f)
            TabIconMotion.People,
            TabIconMotion.Outbox -> TransformOrigin(0.5f, 1f)
            TabIconMotion.Settings -> TransformOrigin.Center
        }
    Box(
        modifier.size(size).graphicsLayer {
            val s = state.scale.value * extraScale
            scaleX = s
            scaleY = s
            rotationZ = state.turn.value
            translationY = state.lift.value.dp.toPx()
            transformOrigin = origin
        },
    ) {
        val fill = state.fill.value
        if (motion == TabIconMotion.Chats) {
            ChatsBubbles(fill = fill, reply = state.reply.value, tint = tint, modifier = Modifier.size(size))
        } else {
            val tintFilter = remember(tint) { ColorFilter.tint(tint) }
            if (outline != null && fill < 1f) {
                Image(outline, null, Modifier.size(size), alpha = 1f - fill, colorFilter = tintFilter)
            }
            if (filled != null && fill > 0f) {
                Image(
                    filled,
                    null,
                    Modifier.size(size).drawWithContent {
                        val scope = this
                        revealFill(fill, bottomUp = motion == TabIconMotion.Outbox) { scope.drawContent() }
                    },
                    colorFilter = tintFilter,
                )
            }
        }
    }
}

/** Clips [content] to the part of the icon the fill has reached: a growing circle, or a rising edge. */
private inline fun DrawScope.revealFill(fill: Float, bottomUp: Boolean, content: DrawScope.() -> Unit) {
    if (fill >= 1f) {
        content()
        return
    }
    if (bottomUp) {
        clipRect(top = size.height * (1f - fill)) { content() }
    } else {
        val radius = size.maxDimension * 0.75f * fill
        val circle = Path().apply { addOval(Rect(center, radius)) }
        clipPath(circle) { content() }
    }
}

/** The animatable parts of one tab icon. All in the icon's own units: degrees, dp, 0..1. */
internal class TabIconAnimation(initialFill: Float) {
    val scale = Animatable(1f)
    val turn = Animatable(0f)
    val lift = Animatable(0f)
    val fill = Animatable(initialFill)
    val reply = Animatable(1f)

    suspend fun snapTo(selected: Boolean) {
        snapShapeToRest()
        fill.snapTo(if (selected) 1f else 0f)
    }

    /** Everything but [fill] at rest: reduce motion snaps the shape and leaves the fill to its fade. */
    private suspend fun snapShapeToRest() {
        scale.snapTo(1f)
        turn.snapTo(0f)
        lift.snapTo(0f)
        reply.snapTo(1f)
    }

    suspend fun playDeselect(motion: AppMotion) = coroutineScope {
        launch { fill.animateTo(0f, motion.fastEffects()) }
        launch { scale.animateTo(1f, motion.fastSpatial()) }
        launch { turn.animateTo(0f, motion.fastSpatial()) }
        launch { lift.animateTo(0f, motion.fastSpatial()) }
        launch { reply.animateTo(1f, motion.fastSpatial()) }
    }

    suspend fun playSelect(icon: TabIconMotion, motion: AppMotion) = coroutineScope {
        launch { fill.animateTo(1f, motion.fastEffects()) }
        if (motion.reduceMotion) {
            snapShapeToRest()
            return@coroutineScope
        }
        when (icon) {
            TabIconMotion.Chats -> {
                turn.snapTo(-12f)
                scale.snapTo(0.86f)
                reply.snapTo(0.2f)
                launch { turn.animateTo(0f, motion.fastSpatial(), initialVelocity = 240f) }
                launch { scale.animateTo(1f, motion.fastSpatial()) }
                launch {
                    delay(ChatsReplyDelayMillis)
                    reply.animateTo(1f, motion.fastSpatial())
                }
            }
            TabIconMotion.People -> {
                scale.snapTo(0.88f)
                launch { scale.animateTo(1f, motion.fastSpatial()) }
                launch { lift.animateTo(0f, motion.fastSpatial(), initialVelocity = -160f) }
            }
            TabIconMotion.Outbox -> {
                lift.snapTo(3f)
                scale.snapTo(0.9f)
                launch { lift.animateTo(0f, motion.fastSpatial(), initialVelocity = -220f) }
                launch { scale.animateTo(1f, motion.fastSpatial()) }
            }
            TabIconMotion.Settings -> {
                scale.snapTo(0.9f)
                turn.snapTo(0f)
                launch { scale.animateTo(1f, motion.defaultSpatial()) }
                launch {
                    turn.animateTo(180f, motion.defaultSpatial())
                    // A gear is the same after half a turn: snap back so the next play starts from 0.
                    turn.snapTo(0f)
                }
            }
        }
    }
}

private const val ChatsReplyDelayMillis = 80L

/**
 * The Chats glyph: a big speech bubble and a small reply bubble in front of it (design N2, 24 dp viewport). Outlined,
 * the big bubble's line stops 1.5 dp short of the small one; filled, a 1.5 dp gap separates them. This needs a cut-out
 * (a clear blend), which a vector drawable cannot express, so the glyph is drawn here from the four paths instead of
 * shipping four drawables. [fill] crossfades outline to filled (the filled one growing out from the centre) and [reply]
 * scales the small bubble about its tail.
 */
@Composable
private fun ChatsBubbles(fill: Float, reply: Float, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val unit = size.minDimension / ChatsViewport
        scale(unit, unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (fill < 1f) drawChats(filled = false, reply = reply, tint = tint.copy(alpha = tint.alpha * (1f - fill)))
        }
        if (fill > 0f) {
            revealFill(fill, bottomUp = false) {
                scale(unit, unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    drawChats(filled = true, reply = reply, tint = tint)
                }
            }
        }
    }
}

private const val ChatsViewport = 24f

private object ChatsPaths {
    val big: Path =
        PathParser().parsePathString("M9.5 2a7.5 7.5 0 1 1-4.6 13.4L2.5 17l.9-3.3A7.5 7.5 0 0 1 9.5 2Z").toPath()
    val small: Path =
        PathParser().parsePathString("M17 11.7a4.8 4.8 0 1 0 3.1 8.5L22 21.5l-.8-2.7A4.8 4.8 0 0 0 17 11.7Z").toPath()

    /** The small bubble's tail, the point it pops out of (0.88, 0.92 of the icon). */
    val smallPivot = androidx.compose.ui.geometry.Offset(0.88f * ChatsViewport, 0.92f * ChatsViewport)
}

private val OutlineStroke = Stroke(width = 2f, join = StrokeJoin.Round)
private val OutlineGap = Stroke(width = 5f, join = StrokeJoin.Round)
private val FilledGap = Stroke(width = 3f, join = StrokeJoin.Round)

/** Draws in the 24-unit viewport. The cut-outs clear only what this glyph drew (the canvas is offscreen). */
private fun DrawScope.drawChats(filled: Boolean, reply: Float, tint: Color) {
    if (tint.alpha <= 0f) return
    drawPath(ChatsPaths.big, tint, style = if (filled) Fill else OutlineStroke)
    withTransform({ scale(reply, reply, pivot = ChatsPaths.smallPivot) }) {
        // Clear the small bubble's footprint plus a ring around it out of the big one, then draw the small one.
        drawPath(ChatsPaths.small, Color.Black, style = Fill, blendMode = BlendMode.Clear)
        drawPath(
            ChatsPaths.small,
            Color.Black,
            style = if (filled) FilledGap else OutlineGap,
            blendMode = BlendMode.Clear,
        )
        drawPath(ChatsPaths.small, tint, style = if (filled) Fill else OutlineStroke)
    }
}

/** The four tab glyphs selected and not, with reduce motion off and on (the still frames match). */
@Preview
@Composable
private fun AnimatedTabIconPreview() {
    Column {
        listOf(false, true).forEach { reduce ->
            run {
                AppTheme(reduceMotion = reduce) {
                    Column(Modifier.padding(8.dp)) {
                        listOf(false, true).forEach { selected ->
                            Row {
                                TabIconMotion.entries.forEach { motion ->
                                    val (outline, filled) =
                                        when (motion) {
                                            TabIconMotion.Chats -> null to null
                                            TabIconMotion.People ->
                                                painterResource(Res.drawable.ic_person) to
                                                    painterResource(Res.drawable.ic_person_filled)
                                            TabIconMotion.Outbox ->
                                                painterResource(Res.drawable.ic_outbox) to
                                                    painterResource(Res.drawable.ic_outbox_filled)
                                            TabIconMotion.Settings ->
                                                painterResource(Res.drawable.ic_settings) to
                                                    painterResource(Res.drawable.ic_settings_filled)
                                        }
                                    AnimatedTabIcon(
                                        motion = motion,
                                        outline = outline,
                                        filled = filled,
                                        selected = selected,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
