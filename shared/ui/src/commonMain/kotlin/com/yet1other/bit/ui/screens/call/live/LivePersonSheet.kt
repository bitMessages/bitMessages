package com.yet1other.bit.ui.screens.call.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.call.live.person.LivePersonComponent
import com.yet1other.bit.feature.call.live.person.LivePersonComponent.Failure
import com.yet1other.bit.feature.call.live.person.PreviewLivePersonComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_live_person_block
import com.yet1other.bit.resources.call_live_person_message
import com.yet1other.bit.resources.call_live_person_mute
import com.yet1other.bit.resources.call_live_person_no_block
import com.yet1other.bit.resources.call_live_person_no_chat
import com.yet1other.bit.resources.call_live_person_spoke
import com.yet1other.bit.resources.call_live_person_unmute
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.ic_chat_bubble
import com.yet1other.bit.resources.ic_volume_off
import com.yet1other.bit.resources.ic_volume_up
import com.yet1other.bit.ui.common.AppSheetSlot
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The sheet of [component], from the slot of the Live call: who speaks, and what the user can do about them. */
@Composable
internal fun LivePersonSheet(component: LivePersonComponent?) {
    AppSheetSlot(component, onDismissRequest = { component?.onDismissed() }) { LivePersonContent(it) }
}

@Composable
internal fun LivePersonContent(component: LivePersonComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val peer = model.peer ?: return Box(modifier.fillMaxWidth().height(LoadingHeight))
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PeerAvatar(peer.avatar, peer.name.initial, 64.dp)
        Text(
            peerNameText(peer.name),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        Text(
            stringResource(Res.string.call_live_person_spoke),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        model.failure?.let { failure ->
            Text(
                stringResource(
                    when (failure) {
                        Failure.Chat -> Res.string.call_live_person_no_chat
                        Failure.Block -> Res.string.call_live_person_no_block
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        GroupedListSection(Modifier.padding(top = 16.dp)) {
            val muteIcon = if (model.isMuted) Res.drawable.ic_volume_up else Res.drawable.ic_volume_off
            val mute = if (model.isMuted) Res.string.call_live_person_unmute else Res.string.call_live_person_mute
            Option(index = 0, muteIcon, mute, component::onMuteClicked)
            Option(
                index = 1,
                Res.drawable.ic_chat_bubble,
                Res.string.call_live_person_message,
                component::onChatClicked,
            )
            Option(
                index = 2,
                Res.drawable.ic_block,
                Res.string.call_live_person_block,
                component::onBlockClicked,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun Option(
    index: Int,
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    GroupedListItem(
        index,
        count = OPTIONS,
        onClick,
        leadingContent = { Icon(painterResource(icon), contentDescription = null, tint = color) },
    ) {
        Text(stringResource(label), color = color)
    }
}

private val LoadingHeight = 240.dp
private const val OPTIONS = 3

@Composable
private fun PersonPreview(model: LivePersonComponent.Model, darkTheme: Boolean) {
    AppTheme(darkTheme = darkTheme) { Surface { LivePersonContent(PreviewLivePersonComponent(model)) } }
}

@Preview
@Composable
private fun LivePersonLightPreview() {
    PersonPreview(LivePersonComponent.Model(previewLivePeer()), darkTheme = false)
}

@Preview
@Composable
private fun LivePersonDarkPreview() {
    PersonPreview(
        LivePersonComponent.Model(previewLivePeer(), isMuted = true, failure = Failure.Chat),
        darkTheme = true,
    )
}
