package com.yet1other.bit.feature.call.start

import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.feature.call.question.CallQuestion
import kotlinx.coroutines.flow.first

/** Lets the user hear Live. It is there always, so nobody is called and nobody hosts it. */
internal class LiveCallStarter(private val calls: CallRepository, private val live: LiveCallRepository) : CallStarter {
    override val with = OngoingCall.With.Live
    override val needsMicrophone = false

    override suspend fun reason(): CallQuestion? =
        when (calls.around.first().own) {
            CallReach.MeshOff -> CallQuestion.MeshOff
            CallReach.ThisPhoneCannot -> CallQuestion.PhoneCannot
            else -> null
        }

    override suspend fun joins(): Boolean = true

    override suspend fun question(): CallQuestion =
        if (live.whoSpeaks.first() == null) CallQuestion.OpenLive else CallQuestion.ListenLive

    override suspend fun start(): Boolean = live.open()
}
