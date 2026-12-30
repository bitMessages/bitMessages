package com.yet1other.bit

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeper
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.root.launch.launchComponent
import com.yet1other.bit.feature.root.link.AppLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The component tree of an app without Android's activity, which has an owner of its own for all this: made by the
 * first [component] that comes after the launch has something to show, over what was restored by then, and kept until
 * the process ends. Whatever [start] says later goes into it. What is asked before waits: the newest link, and C11.
 * Main thread only.
 */
internal class LaunchTree(
    private val start: StateFlow<AppStart>,
    /** Its dispatcher runs at once on the main thread, so no frame comes between an answer and its screen. */
    scope: CoroutineScope,
    private val context: (StateKeeper) -> ComponentContext,
) {
    private var made: LaunchComponent? = null
    private var stateKeeper = StateKeeperDispatcher(savedState = null)
    private var link: AppLink? = null
    private var wipeAsked = false

    init {
        scope.launch { start.collect { now -> now.launch?.let { made?.show(it) } } }
    }

    /** Null while the launch has nothing to show. */
    fun component(): LaunchComponent? =
        made
            ?: start.value.launch?.let { first ->
                launchComponent(context(stateKeeper), first, link).also {
                    made = it
                    if (wipeAsked) it.openWipe()
                }
            }

    fun openLink(link: AppLink) {
        made?.openLink(link) ?: run { this.link = link }
    }

    fun openWipe() {
        component()?.openWipe() ?: run { wipeAsked = true }
    }

    /** Before the first [component]. */
    fun restore(state: SerializableContainer?) {
        stateKeeper = StateKeeperDispatcher(savedState = state)
    }

    /** What was restored and not used yet is saved again. */
    fun save(): SerializableContainer = stateKeeper.save()
}
