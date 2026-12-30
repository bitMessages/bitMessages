package com.yet1other.bit.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_arrow_back
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * What the page of a group and the profile of a person are made of: a hero, tiles and cards that scroll under Back and
 * [actions], which float. [titlePill] fades in once the first item of [content] has scrolled away; its tap scrolls back
 * up.
 */
@Composable
internal fun DetailsPage(
    backLabel: String,
    onBack: () -> Unit,
    snackbars: SnackbarHostState,
    titlePill: @Composable (onClick: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val motion = rememberAppMotion()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    Box(modifier.fillMaxSize().background(GroupedListDefaults.pageColor)) {
        val top = FloatingBarDefaults.topWindowInsets.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + ContentTop, bottom = bottom + 16.dp),
            content = content,
        )
        FloatingTopBar(
            navigationIcon = {
                CircleIconButton(
                    painterResource(Res.drawable.ic_arrow_back),
                    contentDescription = backLabel,
                    onClick = onBack,
                )
            },
            title = {
                AnimatedVisibility(visible = scrolled, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
                    titlePill {
                        scope.launch {
                            if (motion.reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                        }
                    }
                }
            },
            actions = actions,
        )
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
    }
}

/** The bar is 56 dp (48 dp slots and 4 dp padding); the hero starts 8 dp under it. */
private val ContentTop = 64.dp

/**
 * [avatar] of [AvatarSize.Hero], [name] in [MaterialTheme]'s headlineSmall, and [words] under it with middle dots, read
 * with commas.
 */
@Composable
internal fun DetailsHero(
    avatar: @Composable () -> Unit,
    words: List<String>,
    name: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.padding(bottom = 8.dp)) { avatar() }
        name()
        Text(
            text = words.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { contentDescription = words.joinToString(", ") },
        )
    }
}

/**
 * [DetailsTile]s side by side with one size. Under each other at large text, and earlier when the longest word of one
 * does not fit into its share of the width: a word is never broken.
 */
@Composable
internal fun DetailsTiles(tiles: @Composable () -> Unit) {
    val large = isLargeText
    Layout(tiles, Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val width = constraints.maxWidth
        val share = (width - gap * (measurables.size - 1)) / measurables.size.coerceAtLeast(1)
        if (large || measurables.any { it.minIntrinsicWidth(Constraints.Infinity) > share }) {
            val column = measurables.map { it.measure(Constraints.fixedWidth(width)) }
            layout(width, column.sumOf { it.height } + gap * (column.size - 1).coerceAtLeast(0)) {
                var y = 0
                column.forEach {
                    it.place(0, y)
                    y += it.height + gap
                }
            }
        } else {
            val height = measurables.maxOfOrNull { it.minIntrinsicHeight(share) } ?: 0
            val row = measurables.map { it.measure(Constraints.fixed(share, height)) }
            layout(width, height) { row.forEachIndexed { index, tile -> tile.placeRelative(index * (share + gap), 0) } }
        }
    }
}

/** [label]: what a screen reader says for [text]. */
@Composable
internal fun DetailsTile(icon: DrawableResource, text: String, label: String, onClick: () -> Unit) {
    Column(
        modifier =
            Modifier.clip(RoundedCornerShape(GroupedListDefaults.OuterCorner))
                .background(GroupedListDefaults.rowColor)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .heightIn(min = 64.dp)
                .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** A card with one thing to know; with [onClick] it is a button. */
@Composable
internal fun DetailsNote(icon: DrawableResource, title: String, text: String, onClick: (() -> Unit)? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier =
            Modifier.padding(top = GroupedListDefaults.GroupSpacing)
                .fillMaxWidth()
                .clip(GroupedListDefaults.shape(0, 1))
                .background(GroupedListDefaults.rowColor)
                .then(
                    if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                    else Modifier.semantics(mergeDescendants = true) {},
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(start = 8.dp, top = 2.dp).width(AppTokens.Size.icon),
        )
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

/** The last card: the one thing here that takes something away, in the error colour. */
@Composable
internal fun DetailsDangerRow(icon: DrawableResource, text: String, onClick: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    DetailsRow(
        GroupedListDefaults.shape(0, 1),
        Modifier.padding(top = GroupedListDefaults.GroupSpacing),
        minHeight = 56.dp,
        onClick,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = error,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyLarge, color = error)
    }
}

/** A row of a card. [onClick] null: it opens nothing. */
@Composable
internal fun DetailsRow(
    shape: Shape,
    modifier: Modifier = Modifier,
    minHeight: Dp = 64.dp,
    onClick: (() -> Unit)?,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(GroupedListDefaults.rowColor)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .heightIn(min = minHeight)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
