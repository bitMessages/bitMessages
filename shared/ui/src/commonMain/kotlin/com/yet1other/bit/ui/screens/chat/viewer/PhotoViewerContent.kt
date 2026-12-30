package com.yet1other.bit.ui.screens.chat.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent.Event
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent.Photo
import com.yet1other.bit.feature.chat.viewer.PreviewPhotoViewerComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.LightSystemBarIcons
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.common.rememberShare
import com.yet1other.bit.ui.screens.chat.component.OverPhotoColors
import com.yet1other.bit.ui.screens.chat.photo.LocalPhotoPictures
import com.yet1other.bit.ui.screens.chat.photo.PhotoPictures
import com.yet1other.bit.ui.screens.chat.photo.Picture
import com.yet1other.bit.ui.screens.chat.photo.rememberBlur
import com.yet1other.bit.ui.screens.chat.photo.rememberPicture
import com.yet1other.bit.ui.screens.chat.sheet.forward.ForwardSheet
import com.yet1other.bit.ui.screens.chat.sheet.sheetMoment
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C12 for photos (Media.dc.html), black in both themes: a swipe goes to the next photo, two fingers or a double tap
 * zoom, a tap hides and shows what lies over the photo: Close with the sender and the time, the caption, and Share,
 * Save and Forward.
 */
@Composable
internal fun PhotoViewerContent(component: PhotoViewerComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val sheet by component.sheetSlot.subscribeAsState()
    val motion = rememberAppMotion()
    val snackbars = remember { SnackbarHostState() }
    val pictures = remember(component) { PhotoPictures(read = component::photo) }
    var controls by remember { mutableStateOf(true) }
    val pager = rememberPagerState(initialPage = model.position()) { component.model.value.photos.size }

    LightSystemBarIcons()
    EventEffect(component, snackbars)
    LaunchedEffect(pager, component) {
        // The photo and not the page: photos that are loaded before it move it to another page.
        snapshotFlow { pager.settledPage.takeIf { !pager.isScrollInProgress } }
            .distinctUntilChanged()
            .collect { page ->
                page?.let { component.model.value.photos.getOrNull(it) }?.let { component.onPhotoShown(it.key) }
            }
    }
    // The one on the screen was deleted.
    LaunchedEffect(model.current) {
        if (!pager.isScrollInProgress && pager.currentPage != model.position()) pager.scrollToPage(model.position())
    }

    AppTheme(darkTheme = true, reduceMotion = LocalReduceMotion.current) {
        Surface(modifier.fillMaxSize(), color = Color.Black, contentColor = OverPhotoColors.content) {
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalPhotoPictures provides pictures) {
                    HorizontalPager(
                        state = pager,
                        beyondViewportPageCount = 1,
                        pageSpacing = 16.dp,
                        key = { model.photos.getOrNull(it)?.key?.value ?: it },
                    ) { page ->
                        model.photos.getOrNull(page)?.let { photo ->
                            PhotoPage(
                                photo,
                                onScreen = pager.settledPage == page,
                                controls = controls,
                                onTap = { controls = !controls },
                            )
                        }
                    }
                }
                val shown = model.photos.getOrNull(model.position())
                AnimatedVisibility(
                    controls,
                    Modifier.align(Alignment.TopCenter),
                    enter = motion.fadeEnter(),
                    exit = motion.fadeExit(),
                ) {
                    if (shown != null) TopBar(shown, component::onCloseClicked)
                }
                Column(Modifier.align(Alignment.BottomCenter)) {
                    SnackbarHost(
                        snackbars,
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                    )
                    AnimatedVisibility(controls, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
                        BottomBar(shown?.caption.orEmpty(), model.canForward, enabled = !model.busy, component)
                    }
                }
            }
        }
        sheet.child?.instance?.let { key(it) { ForwardSheet(it) } }
    }
}

private fun PhotoViewerComponent.Model.position(): Int = photos.indexOfFirst { it.key == current }.coerceAtLeast(0)

@Composable
private fun TopBar(photo: Photo, onCloseClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(OverPhotoColors.container)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            painterResource(Res.drawable.ic_close),
            stringResource(Res.string.media_close),
            onCloseClick,
            elevated = false,
        )
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(
                photo.sender?.let { peerNameText(it) } ?: stringResource(Res.string.media_you),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(sheetMoment(photo.sentAt), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BottomBar(caption: String, canForward: Boolean, enabled: Boolean, component: PhotoViewerComponent) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(OverPhotoColors.container)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (caption.isNotEmpty()) {
            Text(
                caption,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.widthIn(max = 640.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            CircleIconButton(
                painterResource(Res.drawable.ic_share),
                stringResource(Res.string.media_share),
                component::onShareClicked,
                enabled = enabled,
                elevated = false,
            )
            CircleIconButton(
                painterResource(Res.drawable.ic_download),
                stringResource(Res.string.viewer_save),
                component::onSaveClicked,
                enabled = enabled,
                elevated = false,
            )
            if (canForward) {
                CircleIconButton(
                    painterResource(Res.drawable.ic_forward),
                    stringResource(Res.string.chat_forward),
                    component::onForwardClicked,
                    elevated = false,
                )
            }
        }
    }
}

/** Zoomed, one finger moves the photo; as large as it fits, the finger is the pager's. */
@Composable
private fun PhotoPage(photo: Photo, onScreen: Boolean, controls: Boolean, onTap: () -> Unit) {
    val moment = sheetMoment(photo.sentAt)
    val label =
        photo.sender?.let { stringResource(Res.string.media_photo_description, peerNameText(it), moment) }
            ?: stringResource(Res.string.media_photo_own_description, moment)
    val tapLabel = stringResource(if (controls) Res.string.viewer_hide_controls else Res.string.viewer_show_controls)
    val currentOnTap by rememberUpdatedState(onTap)
    val blur = rememberBlur(photo.blurhash, photo.width, photo.height)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val area = IntSize(constraints.maxWidth, constraints.maxHeight)
        val picture = rememberPicture(photo.key, area, wanted = true)
        val zoom =
            remember(photo.key, area) { Zoom(area.toSize(), Size(photo.width.toFloat(), photo.height.toFloat())) }
        LaunchedEffect(onScreen, zoom) { if (!onScreen) zoom.reset() }
        val image =
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            }
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .pointerInput(zoom) {
                        detectTapGestures(onDoubleTap = zoom::onDoubleTap, onTap = { currentOnTap() })
                    }
                    .pointerInput(zoom) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val fingers = event.changes.count { it.pressed }
                                if (fingers > 1 || (fingers == 1 && zoom.scale > 1f)) {
                                    zoom.change(event.calculateCentroid(), event.calculatePan(), event.calculateZoom())
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .semantics {
                        contentDescription = label
                        role = Role.Image
                        onClick(tapLabel) {
                            currentOnTap()
                            true
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            when (picture) {
                is Picture.Here ->
                    Image(picture.image, contentDescription = null, modifier = image, contentScale = ContentScale.Fit)
                Picture.Missing ->
                    Text(stringResource(Res.string.viewer_broken), style = MaterialTheme.typography.bodyLarge)
                Picture.Loading ->
                    if (blur != null)
                        Image(blur, contentDescription = null, modifier = image, contentScale = ContentScale.Fit)
            }
        }
    }
}

/**
 * How large the photo is and where, over its place as large as it fits in [area]. It never leaves an edge of the screen
 * it could fill.
 */
internal class Zoom(private val area: Size, photo: Size) {
    private val fitted: Size =
        if (photo.width > 0 && photo.height > 0) {
            val fit = minOf(area.width / photo.width, area.height / photo.height)
            Size(photo.width * fit, photo.height * fit)
        } else {
            area
        }

    var scale by mutableFloatStateOf(1f)
        private set

    var offset by mutableStateOf(Offset.Zero)
        private set

    /** The point under the fingers stays under them. */
    fun change(at: Offset, pan: Offset, by: Float) {
        val next = (scale * by).coerceIn(1f, MAX_SCALE)
        val fromMiddle = if (at.isValid()) at - Offset(area.width / 2, area.height / 2) else Offset.Zero
        val moved = fromMiddle - (fromMiddle - offset) * (next / scale) + pan
        val x = ((fitted.width * next - area.width) / 2).coerceAtLeast(0f)
        val y = ((fitted.height * next - area.height) / 2).coerceAtLeast(0f)
        scale = next
        offset = Offset(if (x > 0f) moved.x.coerceIn(-x, x) else 0f, if (y > 0f) moved.y.coerceIn(-y, y) else 0f)
    }

    fun onDoubleTap(at: Offset) {
        if (scale > 1f) reset() else change(at, Offset.Zero, DOUBLE_TAP_SCALE)
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private fun Offset.isValid(): Boolean = this != Offset.Unspecified

    internal companion object {
        const val MAX_SCALE = 5f
        const val DOUBLE_TAP_SCALE = 2.5f
    }
}

@Composable
private fun EventEffect(component: PhotoViewerComponent, snackbars: SnackbarHostState) {
    val share by rememberUpdatedState(rememberShare(component::onShareEnded))
    LaunchedEffect(component, snackbars) {
        component.events.collect { event ->
            val words =
                when (event) {
                    is Event.Share ->
                        if (share(event.path)) return@collect else getString(Res.string.viewer_share_failed)
                    Event.ShareFailed -> getString(Res.string.viewer_share_failed)
                    Event.Saved -> getString(Res.string.viewer_saved)
                    Event.SaveNotAllowed -> getString(Res.string.viewer_save_not_allowed)
                    Event.SaveFailed -> getString(Res.string.viewer_save_failed)
                    is Event.Forwarded ->
                        if (event.toSavedOnly) getString(Res.string.saved_forwarded_snackbar)
                        else getPluralString(Res.plurals.forward_done, event.chats, event.chats)
                    is Event.ForwardFailed ->
                        getString(if (event.toSavedOnly) Res.string.saved_forward_failed else Res.string.forward_failed)
                }
            snackbars.currentSnackbarData?.dismiss()
            snackbars.showSnackbar(words, duration = SnackbarDuration.Short)
        }
    }
}

@Preview
@Composable
private fun PhotoViewerPreview() =
    AppTheme(darkTheme = false) { PhotoViewerContent(remember { PreviewPhotoViewerComponent() }) }
