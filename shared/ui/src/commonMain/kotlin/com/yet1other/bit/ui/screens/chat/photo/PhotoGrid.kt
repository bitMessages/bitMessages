package com.yet1other.bit.ui.screens.chat.photo

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Arrival
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Photo
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.chat_removed
import com.yet1other.bit.resources.ic_delete
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.component.BubbleDefaults
import com.yet1other.bit.ui.screens.chat.component.OverPhotoColors
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val Gap = 2.dp
private val Half = (BubbleDefaults.MediaWidth - Gap) / 2
private val ThirdRow = 100.dp

/**
 * Photos in a grid (Album.dc.html): 264 dp wide, 2 dp gaps. 1 photo in its shape (height 120-320 dp), 2 side by side, 3
 * as one tall tile and two stacked, 4 and more as 2 x 2 with "+N" on the last tile. Every tile is there at once with
 * its blurred picture; the photo takes its place when it is here. Covered photos stay blurred under "Show photo".
 * Hidden from screen readers: the caller labels the album as one. [tiles] learns where the photos are, for a tap.
 */
@Composable
internal fun PhotoGrid(body: Body.Photos, modifier: Modifier = Modifier, tiles: PhotoTiles? = null) {
    val photos = body.photos
    // One label speaks for the whole album: marks under it would be half hidden.
    val noSpace = photos.any { it.arrival == Arrival.NoSpace }
    val allRemoved = photos.isNotEmpty() && photos.all { it.arrival == Arrival.Removed }
    @Composable
    fun tile(index: Int, width: Dp, height: Dp, more: Int? = null) =
        PhotoTile(
            photos[index],
            body.covered,
            marks = !body.covered && !noSpace && !allRemoved,
            width,
            height,
            tiles,
            more,
        )

    Box(modifier.width(BubbleDefaults.MediaWidth).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (photos.size) {
            0 -> Unit
            1 -> tile(0, BubbleDefaults.MediaWidth, photos[0].height())
            2 ->
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    tile(0, Half, Half)
                    tile(1, Half, Half)
                }
            3 ->
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    tile(0, Half, ThirdRow * 2 + Gap)
                    Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
                        tile(1, Half, ThirdRow)
                        tile(2, Half, ThirdRow)
                    }
                }
            else ->
                Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        tile(0, Half, Half)
                        tile(1, Half, Half)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        tile(2, Half, Half)
                        // The last tile is one of those that are not shown.
                        tile(3, Half, Half, more = (photos.size - 3).takeIf { photos.size > 4 })
                    }
                }
        }
        when {
            body.covered -> Chip(Res.drawable.ic_visibility, showPhotosText(photos.size))
            noSpace -> Chip(Res.drawable.ic_error, stringResource(Res.string.chat_no_space))
            allRemoved -> Chip(Res.drawable.ic_delete, stringResource(Res.string.chat_removed))
        }
    }
}

/** The sender's claim: a picture of no size gets a square. */
private fun Photo.height(): Dp {
    val ratio = if (width > 0 && height > 0) width.toFloat() / height else 1f
    return (BubbleDefaults.MediaWidth / ratio).coerceIn(120.dp, 320.dp)
}

/** Where the photos of one message are. Plain holder: a tap asks it, nothing draws from it. */
internal class PhotoTiles {
    private val places = HashMap<MessageKey, LayoutCoordinates>()

    fun put(key: MessageKey, at: LayoutCoordinates) {
        places[key] = at
    }

    fun remove(key: MessageKey) {
        places -= key
    }

    /**
     * The photo under [tap] in [bubble]; null beside them, and for a click without a place (a keyboard, a screen
     * reader).
     */
    fun at(bubble: LayoutCoordinates?, tap: Offset?): MessageKey? {
        if (bubble == null || tap == null || !bubble.isAttached) return null
        return places.entries
            .firstOrNull { (_, tile) -> tile.isAttached && bubble.localBoundingBoxOf(tile).contains(tap) }
            ?.key
    }
}

@Composable
private fun PhotoTile(
    photo: Photo,
    covered: Boolean,
    marks: Boolean,
    width: Dp,
    height: Dp,
    tiles: PhotoTiles?,
    more: Int?,
) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    val size = with(LocalDensity.current) { IntSize(width.roundToPx(), height.roundToPx()) }
    val blur = rememberBlur(photo.blurhash, photo.width, photo.height)
    val picture = rememberPicture(photo.key, size, wanted = !covered && photo.arrival == null)
    if (tiles != null) DisposableEffect(tiles, photo.key) { onDispose { tiles.remove(photo.key) } }
    Box(
        modifier =
            Modifier.size(width, height)
                .background(colors.surfaceContainerHighest)
                .then(if (tiles != null) Modifier.onPlaced { tiles.put(photo.key, it) } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (blur != null)
            Image(blur, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (picture is Picture.Here) {
            // One that was read already is there at once; one that has just come fades in over its blurred picture.
            val alpha = remember(photo.key) { Animatable(if (picture.wasReady) 1f else 0f) }
            LaunchedEffect(photo.key) { alpha.animateTo(1f, motion.defaultEffects()) }
            Image(
                picture.image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value },
                contentScale = ContentScale.Crop,
            )
        }
        val arrival = photo.arrival
        when {
            !marks || more != null -> Unit
            arrival is Arrival.Partly -> PartsProgress(arrival)
            arrival is Arrival.Removed -> RemovedMark()
            arrival is Arrival.NotReceived || picture is Picture.Missing -> BrokenMark()
        }
        if (more != null) {
            Box(Modifier.fillMaxSize().background(OverPhotoColors.container), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(Res.string.chat_album_more, more),
                    style = MaterialTheme.typography.headlineSmall,
                    color = OverPhotoColors.content,
                )
            }
        }
    }
}

/** How many of its parts are here; it turns until the first one is. */
@Composable
private fun PartsProgress(arrival: Arrival.Partly) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        val size = Modifier.padding(6.dp).size(AppTokens.Size.iconLarge)
        if (arrival.here > 0 && arrival.of > 0) {
            CircularProgressIndicator(progress = { arrival.here.toFloat() / arrival.of }, modifier = size)
        } else {
            CircularProgressIndicator(modifier = size)
        }
    }
}

/** One photo of an album that is not on this phone any more. */
@Composable
private fun RemovedMark() =
    Mark(Res.drawable.ic_delete, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)

@Composable
private fun BrokenMark() =
    Mark(Res.drawable.ic_error, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)

@Composable
private fun Mark(icon: DrawableResource, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.padding(8.dp).size(AppTokens.Size.icon),
        )
    }
}

@Composable
private fun Chip(icon: DrawableResource, text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.iconMedium))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun showPhotosText(count: Int): String =
    stringResource(if (count > 1) Res.string.chat_photos_show else Res.string.chat_photo_show)
