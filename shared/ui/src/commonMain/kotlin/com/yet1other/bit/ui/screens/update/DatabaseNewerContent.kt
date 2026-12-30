package com.yet1other.bit.ui.screens.update

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_download
import com.yet1other.bit.resources.update_body
import com.yet1other.bit.resources.update_title
import com.yet1other.bit.ui.screens.root.launch.LaunchMessage
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Package A: the whole app when the database was saved by a newer build. "Update bitMessages" and why, with no button:
 * nothing here may reset, delete or open the file.
 */
@Composable
fun DatabaseNewerContent(modifier: Modifier = Modifier) =
    LaunchMessage(
        icon = painterResource(Res.drawable.ic_download),
        title = stringResource(Res.string.update_title),
        body = stringResource(Res.string.update_body),
        container = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier,
    )

@Preview @Composable private fun DatabaseNewerPreview() = AppTheme(darkTheme = false) { DatabaseNewerContent() }

@Preview @Composable private fun DatabaseNewerDarkPreview() = AppTheme(darkTheme = true) { DatabaseNewerContent() }
