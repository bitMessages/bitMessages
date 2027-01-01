package com.yet1other.bit.data.call

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.messaging.Calls
import com.yet1other.bit.messaging.call.model.CallNow
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

@Inject
internal class DefaultCallRepository(
    private val calls: Calls,
    settings: SettingsRepository,
    dispatchers: AppDispatchers,
) : CallRepository {

    override val around: Flow<CallsAround> =
        combine(calls.support, settings.meshOn, calls.near) { support, meshOn, near ->
                CallsAround(support, meshOn, near.mapKeys { (peer, _) -> peer.toDomain() })
            }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)

    override val call: Flow<Call?> = calls.call.map { it?.toDomain() }

    override val loudness: StateFlow<Float> = calls.loudness

    override suspend fun call(peer: PeerId): Boolean = calls.call(peer.toTransport())

    override fun accept() = calls.accept()

    override fun hangUp() = calls.hangUp()

    override fun mute(on: Boolean) = calls.mute(on)

    override fun speaker(on: Boolean) = calls.speaker(on)

    override fun goOn() = calls.goOn()

    override fun dismiss(id: Long) = calls.dismiss(id)

    private fun CallNow.toDomain() = Call(id, peer.toDomain(), outgoing, stage, muted, speaker)
}
