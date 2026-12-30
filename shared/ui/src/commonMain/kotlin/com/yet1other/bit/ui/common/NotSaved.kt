package com.yet1other.bit.ui.common

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString

/**
 * "Not saved" in [host] for each change the phone could not store; a new one takes the place of one that is showing.
 */
@Composable
internal fun NotSavedEffect(notSaved: Flow<Unit>, host: SnackbarHostState) {
    LaunchedEffect(notSaved, host) {
        notSaved.collectLatest {
            host.showSnackbar(getString(Res.string.common_not_saved), duration = SnackbarDuration.Short)
        }
    }
}

/** [NotSavedEffect] with a host of its own, for a screen that has no other snackbar. */
@Composable
internal fun NotSavedSnackbar(notSaved: Flow<Unit>, modifier: Modifier = Modifier) {
    val host = remember { SnackbarHostState() }
    NotSavedEffect(notSaved, host)
    SnackbarHost(host, modifier)
}
