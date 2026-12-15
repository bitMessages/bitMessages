package com.yet1other.bit.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.IdentityColors
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_bookmark
import com.yet1other.bit.resources.ic_check
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import org.jetbrains.compose.resources.painterResource

/** The design's avatar sizes (Avatar canvas). */
internal object AvatarSize {
    /** Chat title pill, group sender. */
    val Small = 32.dp

    /** Lists: Home, People, members. */
    val Medium = 40.dp

    /** Settings rows. */
    val Large = 56.dp

    /** Settings: your identity. */
    val ExtraLarge = 72.dp

    /** Profile and group hero. */
    val Hero = 96.dp
}

/**
 * The identity circle: [photo] when there is one, else [initial] on the identity colour
 * (fingerprint[0] mod 8); neutral before the key exists ([colorIndex] null). [selected] covers it with a
 * primary check. [badge] draws over the bottom-end corner (see [AvatarBadge]). Decorative for screen
 * readers: the name next to it is read.
 */
@Composable
internal fun IdentityAvatar(
    initial: String,
    colorIndex: Int?,
    size: Dp,
    modifier: Modifier = Modifier,
    photo: Painter? = null,
    selected: Boolean = false,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    val colors = colorIndex?.let { IdentityColors.of(it, LocalDarkTheme.current) }
    val container = colors?.container ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val content = colors?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.size(size).clearAndSetSemantics { }) {
        Box(
            modifier = Modifier.fillMaxSize().clip(CircleShape).background(container),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(initial, style = avatarTextStyle(size), color = content, maxLines = 1)
            }
            if (selected) {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(if (size >= AvatarSize.ExtraLarge) 32.dp else 24.dp),
                    )
                }
            }
        }
        badge?.invoke(this)
    }
}

/**
 * Saved messages (C16): the bookmark on the primary container, in place of an identity avatar. Decorative for screen
 * readers, as [IdentityAvatar].
 */
@Composable
internal fun SavedAvatar(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_bookmark),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(if (size >= AvatarSize.ExtraLarge) 40.dp else size * 0.55f),
        )
    }
}

/** Initial style per size: 32 label-large, 40 title-medium, 56 title-large, 72 headline-medium, 96 display-small. */
@Composable
private fun avatarTextStyle(size: Dp): TextStyle {
    val type = MaterialTheme.typography
    return when {
        size >= AvatarSize.Hero -> type.displaySmall
        size >= AvatarSize.ExtraLarge -> type.headlineMedium
        size >= AvatarSize.Large -> type.titleLarge
        size >= AvatarSize.Medium -> type.titleMedium
        else -> type.labelLarge
    }
}

/**
 * A round badge on an avatar's bottom-end corner, 4 dp outside it, with a 2 dp [ringColor] ring (the page
 * colour behind the avatar). Use it in [IdentityAvatar]'s badge slot: reachability (radar) on lists,
 * the camera on your own avatar in Settings.
 */
@Composable
internal fun BoxScope.AvatarBadge(
    icon: Painter,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    ringColor: Color = MaterialTheme.colorScheme.surface,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier = modifier
            .align(Alignment.BottomEnd)
            .offset(x = 4.dp, y = 4.dp)
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .border(2.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(size - 4.dp))
    }
}

/** QR of [text] on a light tile (dark modules on light ground in both themes, so cameras read it). */
@Composable
internal fun QrTile(text: String, description: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(248.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppTokens.Corner.large))
            .background(Color.White, RoundedCornerShape(AppTokens.Corner.large))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (text.isNotEmpty()) Image(rememberQrCodePainter(text), contentDescription = description, modifier = Modifier.size(216.dp))
    }
}

/** "Fingerprint" and its 8 groups in mono. */
@Composable
internal fun FingerprintBlock(label: String, fingerprint: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            fingerprint,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
