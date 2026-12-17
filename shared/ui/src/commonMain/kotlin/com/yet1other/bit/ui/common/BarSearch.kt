package com.yet1other.bit.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_clear_search
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_search
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Search in the [FloatingTabBar] (design N6 v3, Dec 12): a glass circle at the bar's right end that widens right to
 * left into a compact field while the tab group folds into one Close circle. The tab under it keeps its page and
 * switches its own list to its search state.
 */
@Immutable
internal sealed interface BarSearch {
    /** No slot: the rail and previews. The bar is the tab group alone, 296 dp. */
    data object None : BarSearch

    /** Outbox and Settings: an empty slot, so the bar is 352 dp on every tab. */
    data object Hidden : BarSearch

    data class Available(
        val open: Boolean,
        val query: String,
        /** "Search chats" or "Search people": the closed button's name and the field's hint. */
        val placeholder: String,
        /** 0 at rest, up to 1 while a back gesture is held: the open motion runs backwards. */
        val backProgress: Float,
        val onOpen: () -> Unit,
        val onQueryChange: (String) -> Unit,
        val onClose: () -> Unit,
        /** The keyboard's search key. */
        val onSubmit: () -> Unit,
    ) : BarSearch
}

internal object BarSearchDefaults {
    val Circle = 48.dp
    val Gap = 8.dp

    /** The open field, as wide as the tab group. */
    val FieldWidth = FloatingTabBarDefaults.SlotWidth * 4 + FloatingTabBarDefaults.Padding * 2
}

/**
 * The bar's search slot: the closed glass circle ([fold] 0) or the field ([fold] 1), end edge fixed, width
 * 48 to 296 dp in between. [fieldAlpha] dims the field under reduce motion, where the back gesture is opacity only.
 */
@Composable
internal fun BarSearchSlot(
    search: BarSearch.Available,
    fold: () -> Float,
    fieldAlpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Box(
        modifier
            .layout { measurable, _ ->
                val width = lerp(BarSearchDefaults.Circle.toPx(), BarSearchDefaults.FieldWidth.toPx(), fold()).toInt()
                val circle = BarSearchDefaults.Circle.roundToPx()
                // The open field may grow with a large font, up to the bar's own height; the closed circle stays
                // 48 dp.
                val maxHeight = if (search.open) FloatingTabBarDefaults.Height.roundToPx() else circle
                val placeable = measurable.measure(Constraints(width, width, circle, maxHeight))
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
            .focusRing(focused && !search.open, CircleShape, colors.primary)
            .glassSurface(CircleShape),
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (search.open) {
            CompactSearchField(
                query = search.query,
                placeholder = search.placeholder,
                onQueryChange = search.onQueryChange,
                onSubmit = search.onSubmit,
                onClose = search.onClose,
                // Laid out at full width and clipped by the slot, so the field is revealed from its end edge
                // (right to left, mirrored in a right-to-left layout).
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val width = BarSearchDefaults.FieldWidth.roundToPx()
                        val placeable = measurable.measure(
                            Constraints(width, width, constraints.minHeight, constraints.maxHeight),
                        )
                        layout(constraints.maxWidth, placeable.height) {
                            placeable.placeRelative(constraints.maxWidth - width, 0)
                        }
                    }
                    .graphicsLayer { alpha = fieldAlpha() },
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = interactions,
                        indication = ripple(),
                        role = Role.Button,
                        onClick = search.onOpen,
                    )
                    .semantics { contentDescription = search.placeholder },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_search),
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(AppTokens.Size.icon),
                )
            }
        }
    }
}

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
    startPadding: Dp = 14.dp,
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
