package com.yet1other.bit

import com.yet1other.bit.di.AppGraph

/** Every build without the debug tools (Release, CI): no debug links. */
internal object BuildMode {
    const val LINKS_FROM_OUTSIDE = false

    fun debugLinks(graph: AppGraph): ((String) -> Unit) = {}
}
