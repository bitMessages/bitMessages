package com.yet1other.bit.data.group

import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.MutableStateFlow

/** Writes down what it is asked. [refuses]: as a full disk or a key store that is shut. */
internal class FakeGroupMessaging : GroupMessaging {
    override val reachable = MutableStateFlow(emptySet<PeerId>())
    val asked = ArrayList<String>()
    var refuses: Exception? = null
    var send: SendResult = SendResult.Committed

    /** What the engine does with the rows. */
    var delete: suspend (Long, List<MessageId>) -> Int = { _, _ -> error("not asked") }

    private fun <T> ask(what: String, result: T): T {
        refuses?.let { throw it }
        asked += what
        return result
    }

    override suspend fun meet(peers: Set<PeerId>) = ask("meet ${peers.size}", Unit)

    override suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?) =
        ask("send $chatId $text ${replyTo != null}", send)

    override suspend fun delete(chatId: Long, ids: List<MessageId>) = delete.invoke(chatId, ids)

    override suspend fun create(name: String, members: Set<PeerId>, avatar: Int?): CreateGroupResult =
        ask("create $name ${members.size} $avatar", CreateGroupResult.Invalid)

    override suspend fun add(chatId: Long, members: Set<PeerId>) =
        ask("add $chatId ${members.size}", GroupChangeResult.Done)

    override suspend fun remove(chatId: Long, member: PeerId) = ask("remove $chatId", GroupChangeResult.Done)

    override suspend fun rename(chatId: Long, name: String) = ask("rename $chatId $name", GroupChangeResult.NotAllowed)

    override suspend fun setAvatar(chatId: Long, avatar: Int?) = ask("avatar $chatId $avatar", GroupChangeResult.Done)

    override suspend fun join(chatId: Long) = ask("join $chatId", true)

    override suspend fun leave(chatId: Long) = ask("leave $chatId", Unit)
}
