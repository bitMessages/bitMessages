package com.yet1other.bit.domain.call.group

import com.yet1other.bit.domain.chat.model.ChatId
import kotlinx.coroutines.flow.Flow

/** Calls of groups, which one phone hosts for the others near it (ADR-065). */
interface GroupCallRepository {
    /** The call this phone is in, also once it is over and until [dismiss]; null: none. */
    val call: Flow<GroupCall?>

    /** The places of [GroupCall.people] who speak now. */
    val speaking: Flow<Set<Int>>

    /** The calls that others host now. One for each group: the one that started first. */
    val around: Flow<Map<ChatId, GroupCallAround>>

    /** This phone hosts a call in [chat]. False: it cannot now, or there is a call. Needs the microphone. */
    suspend fun start(chat: ChatId): Boolean

    /** Asks the host of the call that goes on in [chat]. False as with [start], and when none goes on. */
    suspend fun join(chat: ChatId): Boolean

    /** On the phone that hosts, it ends the call for everyone. */
    fun leave()

    fun mute(on: Boolean)

    fun speaker(on: Boolean)

    /** The answer to [GroupCallStage.Talking.asksToGoOn]. */
    fun goOn()

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
