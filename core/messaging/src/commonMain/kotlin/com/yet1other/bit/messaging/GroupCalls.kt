package com.yet1other.bit.messaging

import com.yet1other.bit.messaging.call.model.GroupCallAround
import com.yet1other.bit.messaging.call.model.GroupCallNow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Calls of groups, which one phone hosts for the others (ADR-065 §2). One for the process, over every run. */
interface GroupCalls {
    /** The call this phone is in, also for a moment after its end; null: none. */
    val call: StateFlow<GroupCallNow?>

    /** Who of [GroupCallNow.people] speaks now, one bit for each place. */
    val speaking: StateFlow<Int>

    /** The calls that others host now, by the chat. One for each group: the one that started first. */
    val around: Flow<Map<Long, GroupCallAround>>

    /** This phone hosts a call of the group. False: it cannot, it is not in the group, or there is a call. */
    suspend fun start(chatId: Long): Boolean

    /** Asks the host of the call that goes on in the chat. False as with [start], and when none goes on. */
    suspend fun join(chatId: Long): Boolean

    /** On the phone that hosts, it ends the call for everyone. */
    fun leave()

    fun mute(on: Boolean)

    fun speaker(on: Boolean)

    /** "Yes, still talking". */
    fun goOn()

    /** Takes the call [id] from the screen once it is over. */
    fun dismiss(id: Long)
}
