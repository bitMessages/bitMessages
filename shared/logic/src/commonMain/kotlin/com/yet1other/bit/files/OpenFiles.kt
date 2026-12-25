package com.yet1other.bit.files

import com.yet1other.bit.di.AppGraph
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Deletes the readable copies of files that other apps were given (ADR-049 §4): those an earlier run left now, later ones when the app has not been
 * in front for 10 minutes. [inFront] is the app's. Once per graph, for as long as the process lives: after an emergency wipe, which deletes them
 * all, the store of the old graph does nothing more.
 */
fun AppGraph.followOpenFiles(inFront: Flow<Boolean>) {
    MainScope().launch { fileStore.follow(inFront) }
}
