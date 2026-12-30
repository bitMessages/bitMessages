package com.yet1other.bit.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalDarkTheme

/**
 * Floating bars (canvas G3): controls float over edge-to-edge content with no bar background. Each piece is opaque
 * surface-container-high (circle buttons are tonal), elevation level 2, and a 1 dp outline-variant border in dark
 * theme. Visual margins and gaps are 8 dp: every control sits in a 48 dp slot.
 */
internal object FloatingBarDefaults {
    val ShadowElevation: Dp = AppTokens.Elevation.level2

    /** 40 dp visual controls inside 48 dp slots leave 4 dp; this padding makes the 8 dp visual margin. */
    val BarPadding: Dp = 4.dp

    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

    /** 1 dp outline-variant in dark theme, where the shadow does not show. */
    @Composable
    fun border(): BorderStroke? =
        if (LocalDarkTheme.current) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

    val topWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    /** Includes the keyboard (safeDrawing has the IME), so the composer rides on top of it. */
    val bottomWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
}

/** Fill of a [CircleIconButton]. */
internal enum class CircleIconButtonStyle {
    /** secondary-container: the design's default for bar buttons (back, more, mic, scroll down). */
    Tonal,

    /** surface-container-high, like the title pill. */
    Surface,

    /** primary: Send. */
    Filled,
}

/**
 * A 40 dp circle icon button in a 48 dp touch slot. [elevated] adds the floating shadow (level 2) and the dark-theme
 * border; turn it off for a circle inside another surface. The press shows a state layer; no shape morph, so reduce
 * motion needs nothing extra.
 */
@Composable
internal fun CircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: CircleIconButtonStyle = CircleIconButtonStyle.Tonal,
    elevated: Boolean = true,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val (container, contentColor) =
        when (style) {
            CircleIconButtonStyle.Tonal -> colors.secondaryContainer to colors.onSecondaryContainer
            CircleIconButtonStyle.Surface -> colors.surfaceContainerHigh to colors.onSurfaceVariant
            CircleIconButtonStyle.Filled -> colors.primary to colors.onPrimary
        }
    val border = if (elevated) FloatingBarDefaults.border() else null
    Box(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    onClickLabel = onClickLabel,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.size(AppTokens.Size.floatingControl)
                    .focusRing(focused, CircleShape, colors.primary)
                    .shadow(if (elevated && enabled) FloatingBarDefaults.ShadowElevation else 0.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        if (enabled) container else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContainer),
                    )
                    .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
                    .indication(interactions, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (enabled) contentColor else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContent)
            CompositionLocalProvider(LocalContentColor provides tint) { content() }
        }
    }
}

/** [CircleIconButton] with a 24 dp icon. [contentDescription] is the button's label. */
@Composable
internal fun CircleIconButton(
    painter: Painter,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: CircleIconButtonStyle = CircleIconButtonStyle.Tonal,
    elevated: Boolean = true,
    onClickLabel: String? = null,
) {
    CircleIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = style,
        elevated = elevated,
        onClickLabel = onClickLabel,
    ) {
        Icon(painter, contentDescription, Modifier.size(AppTokens.Size.icon))
    }
}

/**
 * The floating top bar: [navigationIcon] (a back [CircleIconButton]), [title] (usually a [FloatingTitlePill]; it gets
 * the remaining width) and [actions]. No background: content scrolls under it. Pads for the status bar and cutouts
 * ([windowInsets]).
 */
@Composable
internal fun FloatingTopBar(
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = FloatingBarDefaults.topWindowInsets,
    title: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(FloatingBarDefaults.BarPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon?.invoke()
        if (title != null) {
            Box(Modifier.weight(1f), propagateMinConstraints = true) { title() }
        } else {
            Spacer(Modifier.weight(1f))
        }
        actions()
    }
}

/**
 * The title pill: 40 dp high (grows with large text), 48 dp touch target, surface-container-high, level 2. It fills the
 * width it gets (in [FloatingTopBar]: what the circles leave). [avatar] is a 32 dp IdentityAvatar. [titleIcons] are 16
 * dp icons after the name (verified, favourite, muted). [titleContent] draws the title itself (a name with its code),
 * in the style it is given. [status] is the status line ([FloatingTitlePillDefaults] has its pieces); large text takes
 * a second row there, and the pill grows.
 *
 * Screen readers get one node: [contentDescription] (the whole spoken line, default [title]) with [onClickLabel].
 * Without [onClick] the pill is static (e.g. "3 selected").
 */
@Composable
internal fun FloatingTitlePill(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    contentDescription: String? = null,
    avatar: (@Composable () -> Unit)? = null,
    titleIcons: (@Composable RowScope.() -> Unit)? = null,
    titleContent: (@Composable RowScope.(TextStyle) -> Unit)? = null,
    status: (@Composable RowScope.() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val border = FloatingBarDefaults.border()
    val label = contentDescription ?: title
    Box(
        modifier =
            modifier
                .padding(horizontal = 4.dp)
                .heightIn(min = AppTokens.Size.touchTarget)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactions,
                            indication = null,
                            onClickLabel = onClickLabel,
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .semantics(mergeDescendants = true) { this.contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .focusRing(focused, CircleShape, colors.primary)
                    .shadow(FloatingBarDefaults.ShadowElevation, CircleShape)
                    .clip(CircleShape)
                    .background(FloatingBarDefaults.containerColor)
                    .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
                    .then(if (onClick != null) Modifier.indication(interactions, ripple()) else Modifier)
                    .heightIn(min = AppTokens.Size.floatingControl)
                    .padding(start = if (avatar != null) 4.dp else 12.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
                    .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                avatar?.invoke()
                Column(Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val style =
                            if (status == null) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.titleSmall
                        if (titleContent != null) {
                            titleContent(style)
                        } else {
                            Text(
                                text = title,
                                style = style,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (titleIcons != null) {
                            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                                titleIcons()
                            }
                        }
                    }
                    if (status != null) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { status() }
                        }
                    }
                }
            }
        }
    }
}

/** Pieces of the title pill's status line: 16 dp icons and body-small text, joined by [Separator]. */
internal object FloatingTitlePillDefaults {
    @Composable
    fun StatusIcon(painter: Painter, modifier: Modifier = Modifier) {
        Icon(painter, contentDescription = null, modifier = modifier.size(AppTokens.Size.iconSmall))
    }

    @Composable
    fun StatusText(text: String, modifier: Modifier = Modifier) {
        Text(
            text,
            modifier = modifier,
            style = MaterialTheme.typography.bodySmall,
            maxLines = if (isLargeText) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    @Composable
    fun Separator() {
        Text("·", style = MaterialTheme.typography.bodySmall)
    }

    /** A 16 dp icon after the name (verified, favourite, muted). */
    @Composable
    fun TitleIcon(painter: Painter, modifier: Modifier = Modifier) {
        Icon(painter, contentDescription = null, modifier = modifier.size(AppTokens.Size.iconSmall))
    }
}

/**
 * The floating bottom bar of Chat, Group and the Live area: [field] (a [FloatingComposerField] or a
 * [FloatingComposerSurface]) takes the width, [actions] (Send / mic [CircleIconButton]) follow, bottom-aligned so they
 * stay at the field's last line. Pads for navigation bar and keyboard.
 */
@Composable
internal fun FloatingComposerBar(
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = FloatingBarDefaults.bottomWindowInsets,
    field: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(FloatingBarDefaults.BarPadding),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(Modifier.weight(1f).padding(4.dp), propagateMinConstraints = true) { field() }
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.Bottom) { actions() }
    }
}

/** The composer's floating container without a text field (e.g. "You blocked Sam" with Unblock). */
@Composable
internal fun FloatingComposerSurface(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AppTokens.Corner.extraLarge),
        color = FloatingBarDefaults.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = FloatingBarDefaults.ShadowElevation,
        border = FloatingBarDefaults.border(),
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = AppTokens.Size.composerField)
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * The composer field: a 48 dp pill (28 dp corners) that grows to [maxLines] lines, then scrolls inside. [leading] /
 * [trailing] take 48 dp icon buttons (attach); [top] sits above the text (reply preview), [bottom] below it (length
 * counter). No chat logic: value in, changes out. [accessibilityLabel] names the empty field for screen readers
 * ("Message to Sam"); [placeholder] is the visible hint. The focus ring shows while the field has focus.
 */
@Composable
internal fun FloatingComposerField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    accessibilityLabel: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    top: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    maxLines: Int = 5,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textFieldModifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    ComposerFieldFrame(
        empty = value.isEmpty(),
        modifier = modifier,
        placeholder = placeholder,
        accessibilityLabel = accessibilityLabel,
        enabled = enabled,
        leading = leading,
        trailing = trailing,
        top = top,
        bottom = bottom,
        textFieldModifier = textFieldModifier,
        interactionSource = interactionSource,
    ) { fieldModifier, textStyle, interactions, cursorBrush, decorationBox ->
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            maxLines = maxLines,
            interactionSource = interactions,
            cursorBrush = cursorBrush,
            decorationBox = decorationBox,
        )
    }
}

/** The same field for a caller that keeps the cursor itself (the chat, whose emoji section types at it). */
@Composable
internal fun FloatingComposerField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    accessibilityLabel: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    top: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    maxLines: Int = 5,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textFieldModifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    ComposerFieldFrame(
        empty = value.text.isEmpty(),
        modifier = modifier,
        placeholder = placeholder,
        accessibilityLabel = accessibilityLabel,
        enabled = enabled,
        leading = leading,
        trailing = trailing,
        top = top,
        bottom = bottom,
        textFieldModifier = textFieldModifier,
        interactionSource = interactionSource,
    ) { fieldModifier, textStyle, interactions, cursorBrush, decorationBox ->
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            maxLines = maxLines,
            interactionSource = interactions,
            cursorBrush = cursorBrush,
            decorationBox = decorationBox,
        )
    }
}

/** The field's pill around the text field that [field] draws. */
@Composable
private fun ComposerFieldFrame(
    empty: Boolean,
    modifier: Modifier,
    placeholder: String?,
    accessibilityLabel: String?,
    enabled: Boolean,
    leading: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    top: (@Composable () -> Unit)?,
    bottom: (@Composable () -> Unit)?,
    textFieldModifier: Modifier,
    interactionSource: MutableInteractionSource?,
    field:
        @Composable
        (
            modifier: Modifier,
            textStyle: TextStyle,
            interactions: MutableInteractionSource,
            cursorBrush: Brush,
            decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit,
        ) -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AppTokens.Corner.extraLarge)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    Surface(
        modifier = modifier.focusRing(focused, shape, colors.primary),
        shape = shape,
        color = FloatingBarDefaults.containerColor,
        contentColor = colors.onSurface,
        shadowElevation = FloatingBarDefaults.ShadowElevation,
        border = FloatingBarDefaults.border(),
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = AppTokens.Size.composerField)
                    .padding(start = if (leading == null) 16.dp else 0.dp, end = if (trailing == null) 16.dp else 0.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            leading?.invoke()
            Column(
                modifier = Modifier.weight(1f).heightIn(min = AppTokens.Size.composerField).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                top?.invoke()
                field(
                    textFieldModifier
                        .fillMaxWidth()
                        .alpha(if (enabled) 1f else AppTokens.Opacity.disabledContent)
                        .then(
                            // A description on a non-empty field would hide the typed text from TalkBack.
                            if (accessibilityLabel != null && empty) {
                                Modifier.semantics { contentDescription = accessibilityLabel }
                            } else {
                                Modifier
                            },
                        ),
                    textStyle,
                    interactions,
                    SolidColor(colors.primary),
                ) { inner ->
                    Box {
                        if (empty && placeholder != null) {
                            Text(placeholder, style = textStyle.copy(color = colors.onSurfaceVariant), maxLines = 1)
                        }
                        inner()
                    }
                }
                bottom?.invoke()
            }
            trailing?.invoke()
        }
    }
}
