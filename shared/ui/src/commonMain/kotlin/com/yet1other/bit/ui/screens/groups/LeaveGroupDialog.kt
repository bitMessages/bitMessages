package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.groups.leave.PreviewLeaveGroupComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.groups_delete_body
import com.yet1other.bit.resources.groups_delete_confirm
import com.yet1other.bit.resources.groups_delete_title
import com.yet1other.bit.resources.groups_leave_body
import com.yet1other.bit.resources.groups_leave_confirm
import com.yet1other.bit.resources.groups_leave_for_good_body
import com.yet1other.bit.resources.groups_leave_title
import com.yet1other.bit.resources.groups_leave_yours_body
import com.yet1other.bit.resources.ic_delete
import com.yet1other.bit.resources.ic_logout
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "Leave Camp B?" (ADR-061), or "Delete the chat Camp B?" for somebody who was removed. Nothing is drawn until the
 * group is read.
 */
@Composable
internal fun LeaveGroupDialog(component: LeaveGroupComponent) {
    val model by component.model.subscribeAsState()
    val name = "\u2068${model.name ?: return}\u2069"
    ConfirmDialog(
        title =
            stringResource(if (model.removed) Res.string.groups_delete_title else Res.string.groups_leave_title, name),
        text =
            stringResource(
                when {
                    model.removed -> Res.string.groups_delete_body
                    model.yours -> Res.string.groups_leave_yours_body
                    model.creator == null -> Res.string.groups_leave_for_good_body
                    else -> Res.string.groups_leave_body
                },
                // Only the last one names them.
                model.creator?.let { peerNameText(it) }.orEmpty(),
            ),
        icon = painterResource(if (model.removed) Res.drawable.ic_delete else Res.drawable.ic_logout),
        confirmLabel =
            stringResource(if (model.removed) Res.string.groups_delete_confirm else Res.string.groups_leave_confirm),
        onConfirm = component::onLeaveClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
        extra = if (model.notSaved) ({ NotSavedLine() }) else null,
    )
}

/** In a question that stays open because the phone could not store the answer. */
@Composable
internal fun NotSavedLine() {
    Text(
        stringResource(Res.string.common_not_saved),
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = AppTokens.Spacing.space100).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Preview
@Composable
private fun LeaveGroupLightPreview() {
    AppTheme(darkTheme = false) { LeaveGroupDialog(PreviewLeaveGroupComponent()) }
}

@Preview
@Composable
private fun LeaveYourGroupDarkPreview() {
    AppTheme(darkTheme = true) {
        LeaveGroupDialog(PreviewLeaveGroupComponent(LeaveGroupComponent.Model("Camp B", yours = true)))
    }
}
