package com.yet1other.bit.ui.screens.call.bar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.bar.CallBarComponent
import com.yet1other.bit.feature.call.bar.CallBarComponent.GroupCall
import com.yet1other.bit.feature.call.bar.PreviewCallBarComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_bar_full
import com.yet1other.bit.resources.call_bar_host
import com.yet1other.bit.resources.call_bar_join
import com.yet1other.bit.resources.call_bar_people
import com.yet1other.bit.resources.call_bar_title
import com.yet1other.bit.resources.call_group_full
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The bar under the top bar of a group where a call goes on without this phone. */
@Composable
internal fun CallBar(component: CallBarComponent, onJoinClicked: () -> Unit, modifier: Modifier = Modifier) {
    val call = component.model.subscribeAsState().value.call
    // The last one stays for as long as the bar takes to go.
    var shown by remember { mutableStateOf(call) }
    if (call != null) shown = call
    val motion = rememberAppMotion()
    AnimatedVisibility(call != null, modifier, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
        shown?.let { Bar(it, onJoinClicked) }
    }
}

@Composable
private fun Bar(call: GroupCall, onJoinClicked: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(Res.drawable.ic_call_filled),
                contentDescription = null,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(
                    if (call.isFull) stringResource(Res.string.call_group_full)
                    else stringResource(Res.string.call_bar_title, callClock(call.seconds)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    if (call.isFull) stringResource(Res.string.call_bar_full, call.count, CallLimits.GROUP_PEOPLE)
                    else stringResource(Res.string.call_bar_people, names(call), call.count, CallLimits.GROUP_PEOPLE),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!call.isFull) {
                Button(onJoinClicked, settingsButtonShapes(), Modifier.padding(end = 4.dp)) {
                    Text(stringResource(Res.string.call_bar_join))
                }
            }
        }
    }
}

/** "Anna (host), Mariam": the host first, whom to stay near. */
@Composable
private fun names(call: GroupCall): String {
    val host = stringResource(Res.string.call_bar_host, peerNameText(call.host))
    return (listOf(host) + call.others.map { peerNameText(it) }).joinToString(", ")
}

@Composable
private fun BarPreview(call: GroupCall, darkTheme: Boolean) {
    AppTheme(darkTheme = darkTheme) {
        Surface { CallBar(PreviewCallBarComponent(CallBarComponent.Model(call)), onJoinClicked = {}) }
    }
}

@Preview
@Composable
private fun CallBarLightPreview() {
    val others = listOf(PeerName("Mariam", "K7Q2"))
    BarPreview(GroupCall(others, PeerName("Anna", "4F3A"), seconds = 134, isFull = false), darkTheme = false)
}

@Preview
@Composable
private fun CallBarFullDarkPreview() {
    val others = listOf("Mariam", "Daniel", "Nino", "Alex", "Sam").map { PeerName(it, "K7Q2") }
    BarPreview(GroupCall(others, PeerName("Anna", "4F3A"), seconds = 640, isFull = true), darkTheme = true)
}
