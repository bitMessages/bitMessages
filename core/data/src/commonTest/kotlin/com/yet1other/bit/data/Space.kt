package com.yet1other.bit.data

import com.yet1other.bit.media.space.FreeSpace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** A phone with [free] bytes to write. */
internal fun space(dispatcher: CoroutineDispatcher = Dispatchers.Unconfined, free: () -> Long = { Long.MAX_VALUE }) =
    FreeSpace(dispatcher, free)
