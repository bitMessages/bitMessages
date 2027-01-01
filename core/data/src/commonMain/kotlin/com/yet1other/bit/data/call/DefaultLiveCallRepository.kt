package com.yet1other.bit.data.call

import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.messaging.LiveCalls
import com.yet1other.bit.messaging.call.model.LiveCallNow
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Inject
internal class DefaultLiveCallRepository(private val calls: LiveCalls, private val settings: SettingDao) :
    LiveCallRepository {

    override val call: Flow<LiveCall?> = calls.call.map { it?.toDomain() }

    override val whoSpeaks: Flow<PeerId?> = calls.whoSpeaks.map { it?.toDomain() }

    override val loudness: Flow<Float> = calls.loudness

    override val isWarned: Flow<Boolean> = settings.value(WARNED).map { it == YES }.shown("read the settings")

    override suspend fun setWarned() = stored { settings.put(WARNED, YES) }

    override fun open(): Boolean = calls.open()

    override fun leave() = calls.leave()

    override fun talk() = calls.talk()

    override fun stop() = calls.stop()

    override fun mute(peer: PeerId, on: Boolean) = calls.mute(peer.toTransport(), on)

    override fun speaker(on: Boolean) = calls.speaker(on)

    override fun dismiss(id: Long) = calls.dismiss(id)

    private fun LiveCallNow.toDomain() =
        LiveCall(
            id,
            sinceMs,
            voice.toDomain(),
            spokeBefore.map { it.toDomain() },
            muted.mapTo(mutableSetOf()) { it.toDomain() },
            speaker,
            end,
        )

    private fun LiveCallNow.Voice.toDomain(): LiveCallVoice =
        when (this) {
            is LiveCallNow.Voice.Nobody -> LiveCallVoice.Nobody(pauseUntilMs, noMicrophone)
            LiveCallNow.Voice.Starting -> LiveCallVoice.Starting
            is LiveCallNow.Voice.Mine -> LiveCallVoice.Mine(untilMs)
            is LiveCallNow.Voice.Theirs -> LiveCallVoice.Theirs(peer.toDomain(), sound, wasFirst)
        }

    private companion object {
        const val WARNED = "live_call_warned"
        const val YES = "yes"
    }
}
