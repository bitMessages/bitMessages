package com.yet1other.bit.ui.screens.media.main

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.media.main.MediaViewerComponent
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Bearer
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Dialog
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Model
import com.yet1other.bit.feature.media.main.MediaViewerComponent.Picture
import com.yet1other.bit.feature.media.main.MediaViewerComponent.State
import com.yet1other.bit.feature.media.main.MediaViewerComponent.WaitReason
import com.yet1other.bit.feature.media.main.PreviewMediaViewerComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.IdentityColors
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_download
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.ic_image
import com.yet1other.bit.resources.ic_share
import com.yet1other.bit.resources.ic_wifi_tethering
import com.yet1other.bit.resources.media_accept
import com.yet1other.bit.resources.media_accept_description
import com.yet1other.bit.resources.media_bearer_bluetooth
import com.yet1other.bit.resources.media_bearer_fast
import com.yet1other.bit.resources.media_bluetooth_pair
import com.yet1other.bit.resources.media_bluetooth_wait
import com.yet1other.bit.resources.media_cancel
import com.yet1other.bit.resources.media_cancel_description
import com.yet1other.bit.resources.media_close
import com.yet1other.bit.resources.media_decline
import com.yet1other.bit.resources.media_decline_description
import com.yet1other.bit.resources.media_failed
import com.yet1other.bit.resources.media_pair
import com.yet1other.bit.resources.media_paused
import com.yet1other.bit.resources.media_photo_description
import com.yet1other.bit.resources.media_photo_own_description
import com.yet1other.bit.resources.media_progress
import com.yet1other.bit.resources.media_progress_description
import com.yet1other.bit.resources.media_request_description
import com.yet1other.bit.resources.media_request_details
import com.yet1other.bit.resources.media_request_details_plain
import com.yet1other.bit.resources.media_request_title
import com.yet1other.bit.resources.media_retry
import com.yet1other.bit.resources.media_share
import com.yet1other.bit.resources.media_subtitle
import com.yet1other.bit.resources.media_title_description
import com.yet1other.bit.resources.media_waiting_connect
import com.yet1other.bit.resources.media_waiting_fast
import com.yet1other.bit.resources.media_you
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.component.bytesOfText
import com.yet1other.bit.ui.screens.chat.component.bytesText
import com.yet1other.bit.ui.screens.media.dialog.connect.ConnectPhoneDialog
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C12 media viewer (Media.dc.html, Media-states), always dark: Close, the sender with "Today 14:10 · 18 MB" and Share
 * (only once the photo is here), the photo full width with pinch to zoom, and, while the photo is not here, the request
 * or transfer card under it (request with the Bluetooth note and Pair, waiting, progress, paused, failed). Between an
 * iPhone and an Android phone the "Connect to Sam’s phone?" dialog comes first.
 */
@Composable
fun MediaViewerContent(component: MediaViewerComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val dialogSlot by component.dialogSlot.subscribeAsState()

    AppTheme(darkTheme = true, reduceMotion = LocalReduceMotion.current) {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column(Modifier.fillMaxSize()) {
                ViewerTopBar(
                    model,
                    onCloseClicked = component::onCloseClicked,
                    onShareClicked = component::onShareClicked,
                )
                val ready = model.state == State.Ready
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = if (ready) 64.dp else 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ZoomablePhoto(zoomable = ready) { ViewerPhoto(model) }
                }
                if (!ready) {
                    TransferCard(
                        model = model,
                        component = component,
                        modifier =
                            Modifier.align(Alignment.CenterHorizontally)
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                    ),
                                )
                                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                                .widthIn(max = 480.dp)
                                .fillMaxWidth(),
                    )
                }
            }
        }

        dialogSlot.child?.instance?.let { dialog ->
            when (dialog) {
                is Dialog.ConnectPhone -> ConnectPhoneDialog(dialog.component)
            }
        }
    }
}

/** Close (tonal), the title ("Sam K.", "Today 14:10 · 18 MB", a heading) and Share (tonal, only in Ready). */
@Composable
private fun ViewerTopBar(model: Model, onCloseClicked: () -> Unit, onShareClicked: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sender = model.sender ?: stringResource(Res.string.media_you)
    val size = bytesText(model.bytes)
    val description = stringResource(Res.string.media_title_description, sender, model.time, size)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            painter = painterResource(Res.drawable.ic_close),
            contentDescription = stringResource(Res.string.media_close),
            onClick = onCloseClicked,
            elevated = false,
        )
        Column(
            modifier =
                Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = description
                    heading()
                },
        ) {
            Text(
                sender,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(Res.string.media_subtitle, model.time, size),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (model.state == State.Ready) {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_share),
                contentDescription = stringResource(Res.string.media_share),
                onClick = onShareClicked,
                elevated = false,
            )
        }
    }
}

/**
 * The photo at its aspect ratio, as large as fits. Photos are not loaded yet: the identity colour of
 * [Picture.placeholderColor] stands in, with the image icon while the photo is not here.
 */
@Composable
private fun ViewerPhoto(model: Model) {
    val picture = model.picture
    val identity = IdentityColors.of(picture.placeholderColor, dark = true)
    val sender = model.sender
    val description =
        if (sender != null) {
            stringResource(Res.string.media_photo_description, sender, model.fileName)
        } else {
            stringResource(Res.string.media_photo_own_description, model.fileName)
        }
    Box(
        modifier =
            Modifier.aspectRatio(picture.aspectRatio.takeIf { it > 0f } ?: 1f)
                .background(identity.container)
                .semantics {
                    contentDescription = description
                    role = Role.Image
                },
        contentAlignment = Alignment.Center,
    ) {
        if (model.state != State.Ready) {
            Icon(
                painter = painterResource(Res.drawable.ic_image),
                contentDescription = null,
                tint = identity.onContainer,
                modifier = Modifier.size(AppTokens.Size.iconLarge),
            )
        }
    }
}

/** Pinch to zoom (1x to 4x) and pan while zoomed; only when [zoomable]. */
@Composable
private fun ZoomablePhoto(zoomable: Boolean, content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier =
            Modifier.fillMaxSize()
                .clipToBounds()
                .then(
                    if (zoomable) {
                        Modifier.pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, MaxZoom)
                                val maxX = size.width * (scale - 1f) / 2f
                                val maxY = size.height * (scale - 1f) / 2f
                                offset =
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                        y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                                    )
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                val zoomed = if (zoomable) scale else 1f
                scaleX = zoomed
                scaleY = zoomed
                translationX = if (zoomable) offset.x else 0f
                translationY = if (zoomable) offset.y else 0f
            },
        ) {
            content()
        }
    }
}

private const val MaxZoom = 4f

/**
 * The card while the photo is not here (the C12 request and transfer states of Chat.dc.html): the request with Decline
 * / Accept, the Bluetooth 1 MB note and Pair; waiting or progress with Cancel; paused; failed with Retry.
 */
@Composable
private fun TransferCard(model: Model, component: MediaViewerComponent, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val state = model.state) {
                is State.Offered -> RequestBody(model, state, component)
                is State.Waiting ->
                    ProgressBody(
                        model = model,
                        progress = 0f,
                        label =
                            stringResource(
                                when (state.reason) {
                                    WaitReason.Connecting -> Res.string.media_waiting_connect
                                    WaitReason.FastTransfer -> Res.string.media_waiting_fast
                                },
                            ),
                        moving = false,
                        onCancelClicked = component::onCancelClicked,
                    )
                is State.Transferring -> {
                    val amount = bytesOfText(state.doneBytes, model.bytes)
                    ProgressBody(
                        model = model,
                        progress =
                            if (model.bytes > 0) (state.doneBytes.toFloat() / model.bytes).coerceIn(0f, 1f) else 0f,
                        label = stringResource(Res.string.media_progress, amount, bearerText(state.bearer)),
                        moving = true,
                        onCancelClicked = component::onCancelClicked,
                    )
                }
                State.Paused -> {
                    FileHeader(model, icon = Res.drawable.ic_download)
                    Text(
                        text = stringResource(Res.string.media_paused, shortName(model)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                State.Failed -> FailedBody(model, onRetryClicked = component::onRetryClicked)
                State.Ready -> Unit
            }
        }
    }
}

/**
 * "Sam wants to send a photo", "IMG_2041.jpg · Original quality · 18 MB", the Bluetooth note, Pair, Decline / Accept.
 */
@Composable
private fun RequestBody(model: Model, state: State.Offered, component: MediaViewerComponent) {
    val colors = MaterialTheme.colorScheme
    val sender = model.sender ?: stringResource(Res.string.media_you)
    val size = bytesText(model.bytes)
    val description = stringResource(Res.string.media_request_description, sender, model.fileName, size)
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(Res.drawable.ic_download)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.media_request_title, sender), style = MaterialTheme.typography.titleSmall)
            Text(
                text =
                    if (model.originalQuality) {
                        stringResource(Res.string.media_request_details, model.fileName, size)
                    } else {
                        stringResource(Res.string.media_request_details_plain, model.fileName, size)
                    },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
    if (state.needsFastTransfer) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
            Icon(
                painter = painterResource(Res.drawable.ic_bluetooth),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
            Text(
                text =
                    if (state.canPair) {
                        stringResource(Res.string.media_bluetooth_pair)
                    } else {
                        stringResource(Res.string.media_bluetooth_wait, shortName(model))
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.canPair) {
            FilledTonalButton(onClick = component::onPairClicked, contentPadding = ButtonDefaults.SmallContentPadding) {
                Icon(
                    painter = painterResource(Res.drawable.ic_wifi_tethering),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.SmallIconSize),
                )
                Text(
                    stringResource(Res.string.media_pair),
                    modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                )
            }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        val declineDescription = stringResource(Res.string.media_decline_description)
        val acceptDescription = stringResource(Res.string.media_accept_description)
        TextButton(
            onClick = component::onDeclineClicked,
            modifier = Modifier.semantics { contentDescription = declineDescription },
        ) {
            Text(stringResource(Res.string.media_decline))
        }
        TextButton(
            onClick = component::onAcceptClicked,
            modifier = Modifier.semantics { contentDescription = acceptDescription },
        ) {
            Text(stringResource(Res.string.media_accept))
        }
    }
}

/**
 * The file, a progress bar and its line ("7.6 of 18 MB · Fast transfer" or "Waiting to connect"), and Cancel. The bar
 * is wavy while bytes move, flat under reduce motion and while waiting.
 */
@Composable
private fun ProgressBody(
    model: Model,
    progress: Float,
    label: String,
    moving: Boolean,
    onCancelClicked: () -> Unit,
) {
    val motion = rememberAppMotion()
    val percent = (progress * 100).toInt()
    val amount = bytesOfText((progress * model.bytes).toLong(), model.bytes)
    val barDescription = stringResource(Res.string.media_progress_description, percent, amount)
    FileHeader(model, icon = Res.drawable.ic_download)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val barModifier = Modifier.fillMaxWidth().semantics { contentDescription = barDescription }
        if (moving && !motion.reduceMotion) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = barModifier)
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = barModifier)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
    val cancelDescription = stringResource(Res.string.media_cancel_description, model.fileName)
    TextButton(
        onClick = onCancelClicked,
        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
        modifier = Modifier.semantics { contentDescription = cancelDescription },
    ) {
        Icon(
            painterResource(Res.drawable.ic_close),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(stringResource(Res.string.media_cancel), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

/** The file with the error icon ("Not downloaded" for screen readers) and Retry. */
@Composable
private fun FailedBody(model: Model, onRetryClicked: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { FileHeader(model, icon = Res.drawable.ic_download) }
        Icon(
            painter = painterResource(Res.drawable.ic_error),
            contentDescription = stringResource(Res.string.media_failed),
            tint = colors.error,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
    TextButton(onClick = onRetryClicked) { Text(stringResource(Res.string.media_retry)) }
}

/** The 40 dp icon tile and the file name with its size. */
@Composable
private fun FileHeader(model: Model, icon: DrawableResource) {
    val size = bytesText(model.bytes)
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Column {
            Text(
                model.fileName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(size, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A 40 dp small-corner surface tile with a 24 dp on-surface-variant icon. */
@Composable
private fun IconTile(icon: DrawableResource) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier.size(AppTokens.Size.floatingControl)
                .clip(RoundedCornerShape(AppTokens.Corner.small))
                .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
}

/** The sender's first name, as the design writes it in sentences ("Sam is out of range"). */
@Composable
private fun shortName(model: Model): String =
    model.sender?.substringBefore(' ')?.ifEmpty { null } ?: model.sender ?: stringResource(Res.string.media_you)

@Composable
private fun bearerText(bearer: Bearer): String =
    stringResource(
        when (bearer) {
            Bearer.Bluetooth -> Res.string.media_bearer_bluetooth
            Bearer.FastTransfer -> Res.string.media_bearer_fast
        },
    )

@Composable
private fun MediaPreview(state: PreviewMediaViewerComponent.State) {
    // The viewer sets its own dark theme; the outer theme only carries reduce motion.
    AppTheme(darkTheme = false) {
        MediaViewerContent(remember(state) { PreviewMediaViewerComponent(state) })
    }
}

@Preview @Composable private fun MediaViewerPreview() = MediaPreview(PreviewMediaViewerComponent.State.Viewer)

@Preview @Composable private fun MediaRequestPreview() = MediaPreview(PreviewMediaViewerComponent.State.Request)

@Preview
@Composable
private fun MediaRequestUnknownPreview() = MediaPreview(PreviewMediaViewerComponent.State.RequestUnknown)

@Preview @Composable private fun MediaTransferPreview() = MediaPreview(PreviewMediaViewerComponent.State.Transfer)

@Preview @Composable private fun MediaPausedPreview() = MediaPreview(PreviewMediaViewerComponent.State.Paused)

@Preview
@Composable
private fun MediaConnectPhonePreview() = MediaPreview(PreviewMediaViewerComponent.State.ConnectPhone)

@Preview @Composable private fun MediaFailedPreview() = MediaPreview(PreviewMediaViewerComponent.State.Failed)
