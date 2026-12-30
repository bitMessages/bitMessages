package com.yet1other.bit.ui.screens.chat.menu.link

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.menu.link.LinkMenuComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.screens.chat.component.open
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The menu of a link: the link as written, Open, Copy. A dropdown at the box it is put in, which stands at the touch.
 */
@Composable
internal fun LinkMenu(component: LinkMenuComponent) {
    val model by component.model.subscribeAsState()
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    DropdownMenu(
        expanded = true,
        onDismissRequest = component::onDismissed,
        modifier = Modifier.width(232.dp).semantics { paneTitle = model.text },
        shape = RoundedCornerShape(AppTokens.Corner.extraSmall),
        containerColor = colors.surfaceContainerHigh,
        shadowElevation = AppTokens.Elevation.level2,
    ) {
        Text(
            model.text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        LinkMenuItem(Res.string.chat_link_open, Res.drawable.ic_open_in_new) {
            uriHandler.open(model.url)
            component.onOpenClicked()
        }
        LinkMenuItem(Res.string.chat_copy, Res.drawable.ic_content_copy) {
            clipboard.setText(AnnotatedString(model.text))
            component.onCopyClicked()
        }
    }
}

@Composable
private fun LinkMenuItem(text: StringResource, icon: DrawableResource, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(stringResource(text), style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        leadingIcon = {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.icon))
        },
        colors = MenuDefaults.itemColors(textColor = colors.onSurface, leadingIconColor = colors.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}
