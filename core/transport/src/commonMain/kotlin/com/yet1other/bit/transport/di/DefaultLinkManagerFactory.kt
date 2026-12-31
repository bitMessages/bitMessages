package com.yet1other.bit.transport.di

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.LinkManagerFactory
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.radio.BleRadio
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope

@Inject
internal class DefaultLinkManagerFactory(
    private val radio: BleRadio,
    private val clock: MonotonicClock,
    private val random: RandomBytes,
) : LinkManagerFactory {
    override fun create(self: PeerId, scope: CoroutineScope): LinkManager =
        DefaultLinkManager(self, radio, scope, clock, random)
}
