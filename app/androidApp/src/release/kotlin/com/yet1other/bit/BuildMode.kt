package com.yet1other.bit

import com.yet1other.bit.di.AppGraph

/** Release build: no debug tools (checked by :androidApp:checkReleaseHasNoDebugTools). */
internal object BuildMode {
    /** Calls stay out of the releases until they passed on phones. */
    const val CALLS = false

    fun debugLinks(graph: AppGraph): (String) -> Unit = {}
}
