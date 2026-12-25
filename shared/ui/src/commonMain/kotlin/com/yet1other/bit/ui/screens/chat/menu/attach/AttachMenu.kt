package com.yet1other.bit.ui.screens.chat.menu.attach

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.menu.attach.AttachMenuComponent
import com.yet1other.bit.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Photos, Camera and Paste at the attach button. The menu closes before the system's screen comes over it. */
@Composable
internal fun AttachMenu(component: AttachMenuComponent, onPhotos: () -> Unit, onCamera: () -> Unit, onPaste: () -> Unit) {
    val items by component.model.subscribeAsState()
    val title = stringResource(Res.string.chat_attach)
    val choose = { open: () -> Unit ->
        component.onDismissed()
        open()
    }
    DropdownMenu(
        expanded = true,
        onDismissRequest = component::onDismissed,
        modifier = Modifier.widthIn(min = 180.dp).semantics { paneTitle = title },
        shape = RoundedCornerShape(AppTokens.Corner.extraSmall),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = AppTokens.Elevation.level2,
    ) {
        AttachMenuItem(Res.string.chat_attach_photos, Res.drawable.ic_photo_library) { choose(onPhotos) }
        if (items.camera) AttachMenuItem(Res.string.chat_attach_camera, Res.drawable.ic_photo_camera) { choose(onCamera) }
        if (items.paste) AttachMenuItem(Res.string.chat_attach_paste, Res.drawable.ic_image) { choose(onPaste) }
    }
}

@Composable
private fun AttachMenuItem(text: StringResource, icon: DrawableResource, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(stringResource(text), style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.icon)) },
        colors = MenuDefaults.itemColors(textColor = colors.onSurface, leadingIconColor = colors.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}
