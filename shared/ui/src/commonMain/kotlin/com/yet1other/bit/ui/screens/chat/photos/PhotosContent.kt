package com.yet1other.bit.ui.screens.chat.photos

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.feature.chat.photos.PhotosComponent
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Photo
import com.yet1other.bit.feature.chat.photos.PhotosComponent.PhotoStatus
import com.yet1other.bit.feature.chat.photos.PreviewPhotosComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingComposerBar
import com.yet1other.bit.ui.common.FloatingComposerField
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.decodePhoto
import com.yet1other.bit.ui.screens.chat.component.ByteCounter
import com.yet1other.bit.ui.screens.chat.component.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The picked photos before they are sent: one fills the page in its shape, several are square tiles, each with a button
 * that takes it out. They look as the other phone will get them. The caption and Send are where the chat has them.
 */
@Composable
internal fun PhotosContent(component: PhotosComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            FloatingTopBar(
                navigationIcon = {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_close),
                        contentDescription = stringResource(Res.string.common_close),
                        onClick = component::onCloseClicked,
                        enabled = !model.sending,
                    )
                },
                title = {
                    Text(
                        text = pluralStringResource(Res.plurals.chat_photos, model.photos.size, model.photos.size),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                    )
                },
            )
            val sides =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            val single = model.photos.singleOrNull()
            if (single != null) {
                Box(sides.padding(16.dp), contentAlignment = Alignment.Center) {
                    val shape =
                        if (single.width > 0 && single.height > 0) single.width.toFloat() / single.height else 1f
                    PhotoTile(
                        single,
                        number = 1,
                        of = 1,
                        component,
                        enabled = !model.sending,
                        Modifier.aspectRatio(shape),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(144.dp),
                    modifier = sides,
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(model.photos, key = { _, photo -> photo.key }) { index, photo ->
                        PhotoTile(
                            photo,
                            index + 1,
                            model.photos.size,
                            component,
                            enabled = !model.sending,
                            Modifier.aspectRatio(1f).animateItem(),
                        )
                    }
                }
            }
            if (model.leftOut) {
                PageNote(
                    pluralStringResource(Res.plurals.photos_left_out, PhotoLimits.MAX_ALBUM, PhotoLimits.MAX_ALBUM),
                    error = false,
                )
            }
            if (model.sending) PageNote(stringResource(Res.string.status_sending), error = false)
            if (model.notSent) PageNote(stringResource(Res.string.photos_not_sent), error = true)
            FloatingComposerBar(
                actions = {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_send),
                        contentDescription = stringResource(Res.string.photos_send),
                        onClick = component::onSendClicked,
                        enabled = model.canSend,
                        style = CircleIconButtonStyle.Filled,
                    )
                },
                field = {
                    FloatingComposerField(
                        value = model.caption,
                        onValueChange = component::onCaptionChanged,
                        placeholder = stringResource(Res.string.photos_caption),
                        accessibilityLabel = stringResource(Res.string.photos_caption),
                        bottom =
                            model.counter?.let { counter ->
                                { ByteCounter(counter, tooLong = stringResource(Res.string.photos_caption_too_long)) }
                            },
                    )
                },
            )
        }
    }
}

@Composable
private fun PhotoTile(
    photo: Photo,
    number: Int,
    of: Int,
    component: PhotosComponent,
    enabled: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val label =
        stringResource(
            when (photo.status) {
                PhotoStatus.Preparing -> Res.string.photos_tile_preparing
                PhotoStatus.Ready -> Res.string.photos_tile
                PhotoStatus.Unreadable -> Res.string.photos_tile_unreadable
            },
            number,
            of,
        )
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(AppTokens.Corner.large)).background(colors.surfaceContainerHighest),
    ) {
        val size = constraints
        Box(
            Modifier.matchParentSize().clearAndSetSemantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            when (photo.status) {
                PhotoStatus.Preparing -> CircularProgressIndicator(Modifier.size(AppTokens.Size.iconLarge))
                PhotoStatus.Ready -> {
                    val picture = picture(photo.key, component, size.maxWidth, size.maxHeight)
                    if (picture != null)
                        Image(
                            picture,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                }
                PhotoStatus.Unreadable ->
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painterResource(Res.drawable.ic_error),
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(AppTokens.Size.icon),
                        )
                        Text(
                            stringResource(Res.string.photos_unreadable),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
            }
        }
        IconButton(
            onClick = { component.onRemoveClicked(photo.key) },
            modifier = Modifier.align(Alignment.TopEnd),
            enabled = enabled,
        ) {
            Surface(shape = CircleShape, color = colors.surfaceContainerHigh, contentColor = colors.onSurface) {
                Icon(
                    painterResource(Res.drawable.ic_close),
                    contentDescription = stringResource(Res.string.photos_remove, number),
                    modifier = Modifier.padding(6.dp).size(AppTokens.Size.iconMedium),
                )
            }
        }
    }
}

/** Decoded off the main thread at the size of its tile; null until then. */
@Composable
private fun picture(key: String, component: PhotosComponent, width: Int, height: Int): ImageBitmap? {
    val picture by
        produceState<ImageBitmap?>(null, key, component, width, height) {
            val jpeg = component.photo(key) ?: return@produceState
            value = withContext(Dispatchers.Default) { decodePhoto(jpeg, width, height) }
        }
    return picture
}

@Preview
@Composable
private fun PhotosPreview() =
    AppTheme(darkTheme = false) { PhotosContent(PreviewPhotosComponent(leftOut = true, notSent = true)) }
