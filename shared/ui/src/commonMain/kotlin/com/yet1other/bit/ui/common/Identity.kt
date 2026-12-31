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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.AvatarColor
import com.yet1other.bit.resources.AvatarEmoji
import com.yet1other.bit.resources.AvatarInk
import com.yet1other.bit.resources.AvatarPalette
import com.yet1other.bit.resources.AvatarPath
import com.yet1other.bit.resources.AvatarShapes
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
 * The identity circle: [photo] when there is one, else [initial] on the identity colour (fingerprint[0] mod 8); neutral
 * before the key exists ([colorIndex] null). [selected] covers it with a primary check. [badge] draws over the
 * bottom-end corner (see [AvatarBadge]). Decorative for screen readers: the name next to it is read.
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
    AvatarCircle(size, Modifier.background(container), modifier, selected, badge) {
        if (photo != null) {
            Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (initial.length > 1) {
            // Two letters of a group fill the circle, so they do not grow with the text size.
            AvatarText(initial, size * INITIALS_SIZE, content)
        } else {
            Text(initial, style = avatarTextStyle(size), color = content, maxLines = 1)
        }
    }
}

/**
 * The generated avatar of a person (ADR-055 §8): a shape, an emoji or the [initial] of the nickname on a circle that
 * has the same colours in both themes. [selected] and [badge] work as in [IdentityAvatar], and it is decorative for
 * screen readers too: the name next to it is read.
 */
@Composable
internal fun PeerAvatar(
    avatar: Avatar,
    initial: String,
    size: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    val colors = AvatarPalette.colors[avatar.color]
    val edge = avatarEdge(colors.deep, LocalDarkTheme.current)
    AvatarCircle(size, Modifier.avatarBackground(avatar, colors, edge), modifier, selected, badge) {
        when (avatar) {
            is Avatar.Shape -> Unit // Drawn with the circle.
            is Avatar.Emoji -> AvatarText(AvatarEmoji.all[avatar.index], size * EMOJI_SIZE, colors.onContainer)
            is Avatar.Letter -> AvatarText(initial, size * LETTER_SIZE, colors.onContainer)
        }
    }
}

/**
 * The avatar of somebody whose [avatar] may not be known yet: then the [initial] on their identity colour, as before
 * ADR-055.
 */
@Composable
internal fun PeerAvatar(
    avatar: Avatar?,
    initial: String,
    colorIndex: Int?,
    size: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    if (avatar != null) {
        PeerAvatar(avatar, initial, size, modifier, selected, badge)
    } else {
        IdentityAvatar(initial, colorIndex, size, modifier, selected = selected, badge = badge)
    }
}

/**
 * What stands on the circle of [PeerAvatar]: [height] is a part of the avatar, so it does not grow with the font scale.
 */
@Composable
private fun AvatarText(text: String, height: Dp, color: Color) {
    val fontSize = with(LocalDensity.current) { height.toSp() }
    Text(
        text = text,
        style =
            MaterialTheme.typography.titleMedium.copy(
                fontSize = fontSize,
                lineHeight = fontSize,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
        color = color,
        maxLines = 1,
        softWrap = false,
    )
}

/** The circle, its 1 dp [edge] and, for a shape, its paths, scaled from the table's grid to the circle. */
private fun Modifier.avatarBackground(avatar: Avatar, colors: AvatarColor, edge: Color): Modifier = drawBehind {
    drawCircle(colors.container)
    val line = 1.dp.toPx()
    if (edge.isSpecified) drawCircle(edge, radius = (size.minDimension - line) / 2, style = Stroke(line))
    if (avatar is Avatar.Shape) {
        scale(size.minDimension / AvatarShapes.GRID, pivot = Offset.Zero) {
            AvatarShapes.all[avatar.index].paths.forEach { drawAvatarPath(it, colors) }
        }
    }
}

private fun DrawScope.drawAvatarPath(path: AvatarPath, colors: AvatarColor) {
    val color =
        when (path.ink) {
            AvatarInk.Glyph -> colors.onContainer
            AvatarInk.Background -> colors.container
        }
    val style = path.strokeWidth?.let { Stroke(it, cap = StrokeCap.Round, join = StrokeJoin.Round) } ?: Fill
    drawPath(path.path, color, style = style)
}

/** Keeps the circle apart from a page of nearly its own lightness: soft on light, deep on dark. Else there is none. */
private fun avatarEdge(deep: Boolean, dark: Boolean): Color =
    when {
        !deep && !dark -> Color.Black.copy(alpha = 0.06f)
        deep && dark -> Color.White.copy(alpha = 0.16f)
        else -> Color.Unspecified
    }

/** Parts of the avatar's size (ADR-055 §8). */
private const val EMOJI_SIZE = 0.56f
private const val INITIALS_SIZE = 0.38f
private const val LETTER_SIZE = 0.46f

/**
 * The circle of [IdentityAvatar] and [PeerAvatar]: [background] under [content], the check over it, the badge outside.
 */
@Composable
private fun AvatarCircle(
    size: Dp,
    background: Modifier,
    modifier: Modifier,
    selected: Boolean,
    badge: (@Composable BoxScope.() -> Unit)?,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.size(size).clearAndSetSemantics {}) {
        Box(
            modifier = Modifier.fillMaxSize().clip(CircleShape).then(background),
            contentAlignment = Alignment.Center,
        ) {
            content()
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
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clearAndSetSemantics {},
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
 * A round badge on an avatar's bottom-end corner, 4 dp outside it, with a 2 dp [ringColor] ring (the page colour behind
 * the avatar). Use it in [IdentityAvatar]'s badge slot: reachability (radar) on lists, the camera on your own avatar in
 * Settings.
 */
@Composable
internal fun BoxScope.AvatarBadge(
    icon: Painter,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    iconSize: Dp = size - 4.dp,
    ringColor: Color = MaterialTheme.colorScheme.surface,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier =
            modifier
                .align(Alignment.BottomEnd)
                .offset(x = 4.dp, y = 4.dp)
                .size(size)
                .clip(CircleShape)
                .background(containerColor)
                .border(2.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
    }
}

/** QR of [text] on a light tile (dark modules on light ground in both themes, so cameras read it). */
@Composable
internal fun QrTile(text: String, description: String, modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .size(248.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(AppTokens.Corner.large))
                .background(Color.White, RoundedCornerShape(AppTokens.Corner.large))
                .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (text.isNotEmpty())
            Image(rememberQrCodePainter(text), contentDescription = description, modifier = Modifier.size(216.dp))
    }
}

/** "Fingerprint" and its 8 groups in mono. */
@Composable
internal fun FingerprintBlock(label: String, fingerprint: String, modifier: Modifier = Modifier) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            fingerprint,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
