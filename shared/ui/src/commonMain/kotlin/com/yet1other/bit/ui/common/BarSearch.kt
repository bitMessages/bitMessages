package com.yet1other.bit.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_clear_search
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_search
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Search in the [FloatingTabBar] of a tab that has it (Chats and People): a glass field over the tabs. A tap moves it
 * down beside the tab group, which folds into one Close circle, and the keyboard comes up under both. The tab keeps its
 * page and switches its own list to its search state.
 */
@Immutable
internal data class BarSearch(
    val open: Boolean,
    val query: String,
    /** "Search chats" or "Search people": what the closed field says and the open one's hint. */
    val placeholder: String,
    /** 0 at rest, up to 1 while a back gesture is held: the open motion runs backwards. */
    val backProgress: Float,
    val onOpen: () -> Unit,
    val onQueryChange: (String) -> Unit,
    val onClose: () -> Unit,
    /** The keyboard's search key. */
    val onSubmit: () -> Unit,
)

internal object BarSearchDefaults {
    /** The Close circle, and the field's height at the usual text sizes. */
    val Circle = 48.dp
    val Gap = 8.dp

    /** The field leaves the page's margin at both sides and stops growing on a wide window. */
    val MaxWidth = 480.dp

    /** What the closed field adds over the tabs. */
    val Room = Circle + Gap
}

/**
 * The field: over the tabs and as wide as the bar's room ([fold] 0), or in the tabs' row beside the Close circle
 * ([fold] 1). Closed it leaves the end of the row to the create button ([createRoom] 1), and takes that room as it opens. [fieldAlpha] dims it under reduce motion, where the back gesture is opacity only.
 * [enabled] is off while it fades out on a tab that has no search. It blurs the page of [hazeState] by itself: the bar's
 * band ends at its height.
 */
@Composable
internal fun BarSearchField(
    search: BarSearch,
    enabled: Boolean,
    fold: () -> Float,
    createRoom: () -> Float,
    fieldAlpha: () -> Float,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Box(
        modifier
            .layout { measurable, constraints ->
                val open = fold()
                val beside = (BarSearchDefaults.Circle + BarSearchDefaults.Gap).toPx()
                // The spring goes a little past both ends; the field never gets wider than its room.
                val start = (beside * open).roundToInt().coerceIn(0, constraints.maxWidth)
                val end = (beside * createRoom() * (1f - open)).roundToInt()
                val width = (constraints.maxWidth - start - end).coerceIn(0, constraints.maxWidth - start)
                val tabs = FloatingTabBarDefaults.Height.toPx()
                val placeable = measurable.measure(
                    // A large font may make it taller, up to the bar's own height.
                    Constraints(width, width, BarSearchDefaults.Circle.roundToPx(), tabs.roundToInt()),
                )
                val overTabs = constraints.maxHeight - tabs - BarSearchDefaults.Gap.toPx() - placeable.height
                val inTabs = constraints.maxHeight - (tabs + placeable.height) / 2f
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeRelative(start, lerp(overTabs, inTabs, open).roundToInt())
                }
            }
            .graphicsLayer { alpha = fieldAlpha() }
            .focusRing(focused && !search.open, CircleShape, MaterialTheme.colorScheme.primary)
            .glassSurface(CircleShape, hazeState),
    ) {
        if (search.open) {
            CompactSearchField(
                query = search.query,
                placeholder = search.placeholder,
                onQueryChange = search.onQueryChange,
                onSubmit = search.onSubmit,
                onClose = search.onClose,
            )
        } else {
            ClosedSearchField(
                placeholder = search.placeholder,
                modifier = Modifier.clickable(
                    interactionSource = interactions,
                    indication = ripple(),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = search.onOpen,
                ),
            )
        }
    }
}

/** The icon and the hint at the same places as in [CompactSearchField], so that nothing jumps as it opens. */
@Composable
private fun ClosedSearchField(placeholder: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().heightIn(min = BarSearchDefaults.Circle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_search),
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(start = FieldStart).size(20.dp),
        )
        Text(
            text = placeholder,
            style = MaterialTheme.typography.bodyLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp, end = 16.dp),
        )
    }
}

private val FieldStart = 14.dp

/**
 * The folded tab circle while search is open: the Close button over the 48 dp pill, which holds the current tab's
 * icon. [description] is "Close search, back to Chats".
 */
@Composable
internal fun BarSearchClose(description: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Box(
        modifier
            .size(BarSearchDefaults.Circle)
            .focusRing(focused, CircleShape, MaterialTheme.colorScheme.primary)
            .indication(interactions, ripple(bounded = true, radius = BarSearchDefaults.Circle / 2))
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClose)
            .semantics { contentDescription = description },
    )
}

/**
 * The compact search field (N3 v3), 48 dp tall at rest and taller when the font is large: search icon 20 dp, the text in body large, a clear button once
 * there is text. No back arrow: Close is next to it. It takes focus and asks for the keyboard as it appears; Esc
 * closes, the keyboard's search key submits, and clearing keeps focus in the field. The editable text has no content
 * description of its own, so a screen reader reads what was typed; the hint is the field's placeholder text.
 */
@Composable
internal fun CompactSearchField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    startPadding: Dp = FieldStart,
) {
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    Row(modifier.heightIn(min = BarSearchDefaults.Circle), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(Res.drawable.ic_search),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = startPadding).size(20.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 4.dp)
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        onClose()
                        true
                    } else {
                        false
                    }
                },
            textStyle = textStyle,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(placeholder, style = textStyle.copy(color = colors.onSurfaceVariant), maxLines = 1)
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(BarSearchDefaults.Circle)
                    .clickable(role = Role.Button) {
                        onQueryChange("")
                        focus.requestFocus()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_close),
                    contentDescription = stringResource(Res.string.common_clear_search),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
