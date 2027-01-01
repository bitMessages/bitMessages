package com.yet1other.bit

import com.yet1other.bit.di.AppGraph

/** Every build without the debug tools (Release, CI): no debug links. */
internal object BuildMode {
    /** Calls stay out of the releases until they passed on phones. */
    const val CALLS = false

    const val LINKS_FROM_OUTSIDE = false

    fun debugLinks(graph: AppGraph): ((String) -> Unit) = {}
}
