package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.panel.emoji.EmojiPanelComponent
import com.yet1other.bit.feature.chat.panel.emoji.PreviewEmojiPanelComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_emoji_backspace
import com.yet1other.bit.resources.chat_emoji_panel
import com.yet1other.bit.resources.ic_backspace
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.sheet.emoji.CategoryTabs
import com.yet1other.bit.ui.screens.chat.sheet.emoji.EmojiGrid
import com.yet1other.bit.ui.screens.chat.sheet.emoji.headerIndex
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The composer's emoji section, in the keyboard's place under the composer: the category tabs with Backspace at the
 * end, then the reaction picker's grid. A tap types the emoji at the end of the text and the section stays open.
 * [height] follows the keyboard's last height, so the composer does not jump when one replaces the other.
 * [windowInsets]: the navigation bar, which the composer above no longer pads for.
 */
@Composable
internal fun EmojiPanel(
    component: EmojiPanelComponent,
    height: Dp,
    windowInsets: WindowInsets,
    modifier: Modifier = Modifier,
) {
    val model by component.model.subscribeAsState()
    val motion = rememberAppMotion()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val title = stringResource(Res.string.chat_emoji_panel)
    Surface(
        modifier = modifier.fillMaxWidth().semantics { paneTitle = title },
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.windowInsetsPadding(windowInsets).height(height)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CategoryTabs(
                    categories = model.categories,
                    selected = model.category,
                    onClick = { category ->
                        component.onCategoryClicked(category)
                        val index = headerIndex(model.groups, category)
                        if (index != null) {
                            scope.launch {
                                if (motion.reduceMotion) gridState.scrollToItem(index) else gridState.animateScrollToItem(index)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = component::onBackspaceClicked) {
                    Icon(
                        painterResource(Res.drawable.ic_backspace),
                        contentDescription = stringResource(Res.string.chat_emoji_backspace),
                        modifier = Modifier.size(AppTokens.Size.icon),
                    )
                }
            }
            EmojiGrid(
                groups = model.groups,
                state = gridState,
                onClick = component::onEmojiClicked,
                insert = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The default height before the keyboard has been seen on this screen. */
internal val EmojiPanelDefaultHeight = 280.dp

@Preview
@Composable
private fun EmojiPanelPreview() {
    AppTheme {
        EmojiPanel(PreviewEmojiPanelComponent(), height = EmojiPanelDefaultHeight, windowInsets = WindowInsets(0, 0, 0, 0))
    }
}
