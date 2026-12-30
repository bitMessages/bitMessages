package com.yet1other.bit.ui.screens.chat.sheet.emoji

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.Emoji
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory
import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.GroupTitle
import com.yet1other.bit.feature.chat.sheet.emoji.PreviewEmojiPickerComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AppSearchBar
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The emoji picker for reactions (Reactions-more, Chat.dc.html "reaction-picker", "reaction-picker-search"): "Add a
 * reaction", the search field, the category tabs while browsing, then the groups as a grid of 48 dp cells (at most 392
 * dp high, scrolling). Your emoji are highlighted on secondary-container; a tap adds an emoji or removes yours. A tab
 * scrolls the grid to its group. The footer explains the tap.
 */
@Composable
internal fun EmojiPickerSheet(component: EmojiPickerComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed) {
        EmojiPickerBody(component)
    }
}

@Composable
private fun EmojiPickerBody(component: EmojiPickerComponent) {
    val model by component.model.subscribeAsState()
    val motion = rememberAppMotion()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val title = stringResource(Res.string.chatsheet_emoji_title)
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
        )
        AppSearchBar(
            query = model.query,
            onQueryChange = { if (it.isEmpty()) component.onQueryCleared() else component.onQueryChanged(it) },
            placeholder = stringResource(Res.string.chatsheet_emoji_search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        )
        if (!model.searching && model.categories.isNotEmpty()) {
            CategoryTabs(
                modifier = Modifier.fillMaxWidth(),
                categories = model.categories,
                selected = model.category,
                onClick = { category ->
                    component.onCategoryClicked(category)
                    val index = headerIndex(model.groups, category)
                    if (index != null) {
                        scope.launch {
                            if (motion.reduceMotion) gridState.scrollToItem(index)
                            else gridState.animateScrollToItem(index)
                        }
                    }
                },
            )
        }
        EmojiGrid(
            groups = model.groups,
            state = gridState,
            onClick = component::onEmojiClicked,
            modifier = Modifier.weight(1f, fill = false).heightIn(max = 392.dp),
        )
        Text(
            text =
                stringResource(
                    if (model.searching) Res.string.chatsheet_emoji_footer_search
                    else Res.string.chatsheet_emoji_footer_browse,
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
        )
    }
}

/**
 * The tab row (role tab, label = category name): 48 dp cells, the selected one a secondary-container pill. Shared with
 * the composer's emoji section ([com.yet1other.bit.ui.screens.chat.component.EmojiPanel]).
 */
@Composable
internal fun CategoryTabs(
    categories: List<EmojiCategory>,
    selected: EmojiCategory,
    onClick: (EmojiCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(Res.string.chatsheet_emoji_categories)
    Row(
        modifier =
            modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .semantics { contentDescription = label }
                .selectableGroup(),
    ) {
        categories.forEach { category ->
            CategoryTab(category = category, selected = category == selected, onClick = { onClick(category) })
        }
    }
}

@Composable
private fun CategoryTab(category: EmojiCategory, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val name = stringResource(category.label)
    Box(
        modifier =
            Modifier.size(AppTokens.Size.touchTarget)
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.Tab,
                    interactionSource = interactions,
                    indication = null,
                )
                .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .padding(4.dp)
                    .focusRing(focused, CircleShape, colors.primary)
                    .clip(CircleShape)
                    .background(if (selected) colors.secondaryContainer else Color.Transparent)
                    .indication(interactions, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (selected) category.filledIcon else category.icon),
                contentDescription = null,
                tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
    }
}

/** The groups as 48 dp cells under their headers. [insert]: a tap types the emoji (the composer) rather than reacts. */
@Composable
internal fun EmojiGrid(
    groups: List<EmojiPickerComponent.Group>,
    state: LazyGridState,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    insert: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(bottom = 4.dp),
) {
    LazyVerticalGrid(
        columns = GridCells.FixedSize(AppTokens.Size.touchTarget),
        modifier = modifier.fillMaxWidth(),
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.Center,
    ) {
        groups.forEachIndexed { groupIndex, group ->
            item(key = "h$groupIndex", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                GroupHeader(group.title)
            }
            group.emoji.forEachIndexed { emojiIndex, emoji ->
                item(key = "e$groupIndex-$emojiIndex", contentType = "emoji") {
                    EmojiCell(emoji = emoji, insert = insert, onClick = { onClick(emoji.emoji) })
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: GroupTitle) {
    Text(
        text =
            when (title) {
                is GroupTitle.Category -> stringResource(title.category.label)
                is GroupTitle.Results ->
                    pluralStringResource(Res.plurals.chatsheet_emoji_results, title.count, title.count)
            },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp).semantics {
                heading()
            },
    )
}

/**
 * A 48 dp emoji cell: the emoji at 28 dp (it does not grow with the font scale, the cell is fixed), yours on a
 * secondary-container square with large corners. The press shrinks it to 88 % with medium corners (the motion scheme's
 * fast spatial spring; instant under reduce motion). Read as its name, "selected" when yours.
 */
@Composable
private fun EmojiCell(emoji: Emoji, insert: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, motion.fastSpatial(), label = "emojiScale")
    val corner by
        animateDpAsState(
            targetValue =
                when {
                    pressed -> AppTokens.Corner.medium
                    emoji.mine -> AppTokens.Corner.large
                    else -> AppTokens.Size.touchTarget / 2
                },
            animationSpec = motion.fastSpatial(),
            label = "emojiCorner",
        )
    val shape = RoundedCornerShape(corner)
    val action =
        stringResource(
            when {
                insert -> Res.string.chat_emoji_insert
                emoji.mine -> Res.string.chatsheet_emoji_remove
                else -> Res.string.chatsheet_emoji_react
            },
        )
    val emojiSize = with(LocalDensity.current) { 28.dp.toSp() }
    Box(
        modifier =
            Modifier.size(AppTokens.Size.touchTarget)
                .focusRing(focused, shape, colors.primary)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(if (emoji.mine) colors.secondaryContainer else Color.Transparent)
                .clickable(
                    interactionSource = interactions,
                    indication = ripple(),
                    onClickLabel = action,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics {
                    contentDescription = emoji.name
                    selected = emoji.mine
                },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji.emoji,
            fontSize = emojiSize,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Index of [category]'s header item in the grid (each group is its header, then its emoji). */
internal fun headerIndex(groups: List<EmojiPickerComponent.Group>, category: EmojiCategory): Int? {
    var index = 0
    for (group in groups) {
        val title = group.title
        if (title is GroupTitle.Category && title.category == category) return index
        index += 1 + group.emoji.size
    }
    return null
}

private val EmojiCategory.label: StringResource
    get() =
        when (this) {
            EmojiCategory.Recent -> Res.string.chatsheet_emoji_cat_recent
            EmojiCategory.Smileys -> Res.string.chatsheet_emoji_cat_smileys
            EmojiCategory.Animals -> Res.string.chatsheet_emoji_cat_animals
            EmojiCategory.Food -> Res.string.chatsheet_emoji_cat_food
            EmojiCategory.Travel -> Res.string.chatsheet_emoji_cat_travel
            EmojiCategory.Activities -> Res.string.chatsheet_emoji_cat_activities
            EmojiCategory.Objects -> Res.string.chatsheet_emoji_cat_objects
            EmojiCategory.Symbols -> Res.string.chatsheet_emoji_cat_symbols
            EmojiCategory.Flags -> Res.string.chatsheet_emoji_cat_flags
        }

private val EmojiCategory.icon: DrawableResource
    get() =
        when (this) {
            EmojiCategory.Recent -> Res.drawable.ic_schedule
            EmojiCategory.Smileys -> Res.drawable.ic_sentiment_satisfied
            EmojiCategory.Animals -> Res.drawable.ic_emoji_nature
            EmojiCategory.Food -> Res.drawable.ic_emoji_food_beverage
            EmojiCategory.Travel -> Res.drawable.ic_emoji_transportation
            EmojiCategory.Activities -> Res.drawable.ic_emoji_events
            EmojiCategory.Objects -> Res.drawable.ic_emoji_objects
            EmojiCategory.Symbols -> Res.drawable.ic_emoji_symbols
            EmojiCategory.Flags -> Res.drawable.ic_emoji_flags
        }

private val EmojiCategory.filledIcon: DrawableResource
    get() =
        when (this) {
            EmojiCategory.Recent -> Res.drawable.ic_schedule_filled
            EmojiCategory.Smileys -> Res.drawable.ic_sentiment_satisfied_filled
            EmojiCategory.Animals -> Res.drawable.ic_emoji_nature_filled
            EmojiCategory.Food -> Res.drawable.ic_emoji_food_beverage_filled
            EmojiCategory.Travel -> Res.drawable.ic_emoji_transportation_filled
            EmojiCategory.Activities -> Res.drawable.ic_emoji_events_filled
            EmojiCategory.Objects -> Res.drawable.ic_emoji_objects_filled
            EmojiCategory.Symbols -> Res.drawable.ic_emoji_symbols_filled
            EmojiCategory.Flags -> Res.drawable.ic_emoji_flags_filled
        }

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun EmojiPickerPreviewFrame(dark: Boolean, query: String) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 28.dp)) { EmojiPickerBody(PreviewEmojiPickerComponent(query = query)) }
        }
    }
}

@Preview @Composable private fun EmojiPickerLightPreview() = EmojiPickerPreviewFrame(dark = false, query = "")

@Preview @Composable private fun EmojiPickerDarkSearchPreview() = EmojiPickerPreviewFrame(dark = true, query = "fire")
