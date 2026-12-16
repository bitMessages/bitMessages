package com.yet1other.bit.di

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.messaging.MeshRuntime
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.runtime.DefaultMessaging

/**
 * What the platform apps take from the graph. The `@DependencyGraph` itself lives in each platform
 * source set ([AndroidAppGraph], `NativeAppGraph` in nativeMain) so it can provide platform-only bindings.
 */
interface AppGraph {
    val rootComponentFactory: RootComponent.Factory

    /**
     * Read at launch: it starts the mesh once an identity exists and Bluetooth is allowed (no app starts the
     * runtime itself any more).
     */
    val identityRepository: IdentityRepository

    /** Saved messages: a wipe keeps them when the user switched "Also erase Saved messages" off (SavedKeep). */
    val savedMessages: SavedMessagesRepository

    /** What SavedKeep reads Saved messages through before a wipe. */
    val chatRepository: ChatRepository

    /** The mode of the mesh: the Android foreground service follows it. */
    val meshRuntime: MeshRuntime

    /** For the debug tools of debug builds. */
    val messaging: Messaging

    /** The counters as one line, no identifiers (debug tools). */
    fun diagnostics(): String {
        val runtime = messaging as? DefaultMessaging
        val state = identityRepository.state.value::class.simpleName
        return "mode=${runtime?.mode?.value} identity=$state ${runtime?.diagnostics()}"
    }

    /** Debug tools: a timeline mark, the device-test link drop, and the forced stuck reopen. */
    fun debugMark() {
        (messaging as? DefaultMessaging)?.debugMark()
    }

    fun debugDropLinks() {
        (messaging as? DefaultMessaging)?.debugDropLinks()
    }

    fun debugForceStuckReopen(enabled: Boolean) {
        (messaging as? DefaultMessaging)?.debugForceStuckReopen(enabled)
    }
}
