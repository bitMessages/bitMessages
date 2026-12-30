package com.yet1other.bit.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens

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
