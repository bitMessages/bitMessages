package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Item
import com.yet1other.bit.feature.chat.panel.attach.PreviewAttachPanelComponent
import com.yet1other.bit.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The composer's attach section, in the keyboard's place as [EmojiPanel]: a round button with a word under it for
 * everything that can be attached. It fills the room [BelowComposer] gives it; what does not fit there scrolls, and
 * ends above the navigation bar. It takes the focus from the field, so that Escape on a keyboard comes here.
 */
@Composable
internal fun AttachPanel(component: AttachPanelComponent, onItemClick: (Item) -> Unit, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.chat_attach)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        modifier =
            modifier
                .fillMaxSize()
                .semantics { paneTitle = title }
                .onKeyEvent { event ->
                    if (event.key != Key.Escape) return@onKeyEvent false
                    if (event.type == KeyEventType.KeyUp) component.onCloseClicked()
                    true
                }
                .focusRequester(focus)
                .focusable(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            Alignment.TopCenter,
        ) {
            BoxWithConstraints(Modifier.widthIn(max = 600.dp)) {
                val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyVerticalGrid(
                    columns =
                        GridCells.Fixed(attachColumns(maxWidth - SidePadding * 2, LocalDensity.current.fontScale)),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(start = SidePadding, end = SidePadding, top = 12.dp, bottom = 12.dp + bottom),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(model.items, key = { it.name }) { item ->
                        AttachButton(item, onClick = { onItemClick(item) })
                    }
                }
            }
        }
    }
}

private val SidePadding = 12.dp

/** Four, or fewer where the words of a large text would not have room for themselves. */
internal fun attachColumns(width: Dp, fontScale: Float): Int =
    (width / (68.dp * fontScale.coerceAtLeast(1f))).toInt().coerceIn(2, 4)

@Composable
private fun AttachButton(item: Item, onClick: () -> Unit) {
    val (icon, text, hue) =
        when (item) {
            Item.Photos -> Triple(Res.drawable.ic_photo_library_filled, Res.string.chat_attach_photos, 5)
            Item.Camera -> Triple(Res.drawable.ic_photo_camera_filled, Res.string.chat_attach_camera, 0)
            Item.File -> Triple(Res.drawable.ic_description_filled, Res.string.chat_attach_file, 6)
            Item.Paste -> Triple(Res.drawable.ic_content_paste_filled, Res.string.chat_attach_paste, 3)
        }
    // The hues of the people: they are the same in every colour palette, and each has a colour that is read on it.
    val colors = IdentityColors.of(hue, LocalDarkTheme.current)
    Column(
        modifier =
            Modifier.clip(RoundedCornerShape(AppTokens.Corner.large))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(60.dp).background(colors.container, CircleShape), Alignment.Center) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = colors.onContainer,
            )
        }
        Text(
            stringResource(text),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview
@Composable
private fun AttachPanelPreview() {
    AppTheme {
        AttachPanel(PreviewAttachPanelComponent(), onItemClick = {}, Modifier.height(EmojiPanelDefaultHeight))
    }
}
