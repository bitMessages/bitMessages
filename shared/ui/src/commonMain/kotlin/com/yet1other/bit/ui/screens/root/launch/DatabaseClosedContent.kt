package com.yet1other.bit.ui.screens.root.launch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.feature.root.launch.PreviewDatabaseClosedComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.database_broken_body
import com.yet1other.bit.resources.database_broken_title
import com.yet1other.bit.resources.database_damaged_body
import com.yet1other.bit.resources.database_damaged_title
import com.yet1other.bit.resources.database_erase
import com.yet1other.bit.resources.database_not_ready_body
import com.yet1other.bit.resources.database_not_ready_title
import com.yet1other.bit.resources.database_now_body
import com.yet1other.bit.resources.database_now_title
import com.yet1other.bit.resources.database_older_body
import com.yet1other.bit.resources.database_try_again
import com.yet1other.bit.resources.database_trying
import com.yet1other.bit.resources.database_unreadable_body
import com.yet1other.bit.resources.database_unreadable_title
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.ic_lock
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * ADR-006 §6: the whole app when its database cannot be opened, as the "Update" screen beside it. "Try again" always;
 * "Erase and start over" only when the messages cannot be read. It opens C11 with its hold, so nothing here asks a
 * second question.
 */
@Composable
fun DatabaseClosedContent(component: DatabaseClosedComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val colors = MaterialTheme.colorScheme
    LaunchMessage(
        icon = painterResource(if (model.why.passes) Res.drawable.ic_lock else Res.drawable.ic_error),
        title =
            stringResource(
                when (model.why) {
                    Why.NotNow -> Res.string.database_now_title
                    Why.NotReady -> Res.string.database_not_ready_title
                    Why.DamagedKey -> Res.string.database_damaged_title
                    Why.Damaged -> Res.string.database_broken_title
                    Why.Unreadable,
                    Why.OlderVersion -> Res.string.database_unreadable_title
                },
            ),
        body =
            stringResource(
                when (model.why) {
                    Why.NotNow -> Res.string.database_now_body
                    Why.NotReady -> Res.string.database_not_ready_body
                    Why.DamagedKey -> Res.string.database_damaged_body
                    Why.Damaged -> Res.string.database_broken_body
                    Why.Unreadable -> Res.string.database_unreadable_body
                    Why.OlderVersion -> Res.string.database_older_body
                },
            ),
        container = if (model.why.passes) colors.primaryContainer else colors.errorContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = component::onTryAgainClicked,
                enabled = !model.trying,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                if (model.trying) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp).size(18.dp),
                        color = LocalContentColor.current,
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    stringResource(if (model.trying) Res.string.database_trying else Res.string.database_try_again),
                    textAlign = TextAlign.Center,
                )
            }
            if (model.canErase) {
                TextButton(
                    onClick = component::onEraseClicked,
                    enabled = model.eraseEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                ) {
                    Text(stringResource(Res.string.database_erase), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ClosedPreview(why: Why, dark: Boolean = false, trying: Boolean = false) =
    AppTheme(darkTheme = dark) {
        DatabaseClosedContent(remember { PreviewDatabaseClosedComponent(why, trying) })
    }

@Preview @Composable private fun NotNowPreview() = ClosedPreview(Why.NotNow)

@Preview @Composable private fun NotNowDarkPreview() = ClosedPreview(Why.NotNow, dark = true)

@Preview @Composable private fun NotNowTryingPreview() = ClosedPreview(Why.NotNow, trying = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun NotNowLargeTextPreview() = ClosedPreview(Why.NotNow)

@Preview @Composable private fun NotReadyPreview() = ClosedPreview(Why.NotReady)

@Preview @Composable private fun NotReadyDarkPreview() = ClosedPreview(Why.NotReady, dark = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun NotReadyLargeTextPreview() = ClosedPreview(Why.NotReady)

@Preview @Composable private fun DamagedKeyPreview() = ClosedPreview(Why.DamagedKey)

@Preview @Composable private fun DamagedKeyDarkPreview() = ClosedPreview(Why.DamagedKey, dark = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun DamagedKeyLargeTextPreview() = ClosedPreview(Why.DamagedKey)

@Preview @Composable private fun UnreadablePreview() = ClosedPreview(Why.Unreadable)

@Preview @Composable private fun UnreadableDarkPreview() = ClosedPreview(Why.Unreadable, dark = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun UnreadableLargeTextPreview() = ClosedPreview(Why.Unreadable)

@Preview @Composable private fun DamagedPreview() = ClosedPreview(Why.Damaged)

@Preview @Composable private fun DamagedDarkPreview() = ClosedPreview(Why.Damaged, dark = true)

@Preview @Composable private fun DamagedTryingPreview() = ClosedPreview(Why.Damaged, trying = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun DamagedLargeTextPreview() = ClosedPreview(Why.Damaged)

@Preview @Composable private fun OlderVersionPreview() = ClosedPreview(Why.OlderVersion)

@Preview @Composable private fun OlderVersionDarkPreview() = ClosedPreview(Why.OlderVersion, dark = true)

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun OlderVersionLargeTextPreview() = ClosedPreview(Why.OlderVersion)
