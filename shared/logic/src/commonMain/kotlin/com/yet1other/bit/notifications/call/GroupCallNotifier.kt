package com.yet1other.bit.notifications.call

import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.notifications.notificationName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Tells about the calls of groups near this phone, for as long as [this] graph lives. Main thread, once per graph. */
fun AppGraph.announceGroupCalls(
    presenter: GroupCallNotificationPresenter,
    inFront: Flow<Boolean>,
): GroupCallNotifier =
    GroupCallNotifier(
            inputs =
                combine(
                    groupCallRepository.around,
                    chatRepository.chats(),
                    ongoingCalls.call,
                    notificationSettings.messages,
                    inFront,
                    GroupCallNotifier::Inputs,
                ),
            peers = peerRepository,
            wipe = wipeService.state,
            presenter = presenter,
            scope = MainScope(),
        )
        .also { it.start() }

/**
 * A call that somebody starts in a group rings on no phone: while the app is not in front, each call is one quiet
 * notification, which goes with the call. A call that the user could see in the app, or of a muted group, gets none.
 */
class GroupCallNotifier
internal constructor(
    private val inputs: Flow<Inputs>,
    private val peers: PeerRepository,
    private val wipe: Flow<WipeState>,
    private val presenter: GroupCallNotificationPresenter,
    private val scope: CoroutineScope,
) {
    internal data class Inputs(
        val calls: Map<ChatId, GroupCallAround>,
        val chats: List<ChatSummary>,
        val ongoing: OngoingCall?,
        val messagesOn: Boolean,
        val inFront: Boolean,
    )

    private data class News(val chat: ChatId, val group: String, val call: GroupCallAround)

    /** When the call that each group had last was started. */
    private val known = HashMap<ChatId, Long>()
    private val shown = HashSet<ChatId>()

    internal fun start() {
        presenter.clearAll()
        scope.launch {
            // Never again in this graph: the names it reads are being erased.
            wipe.first { it is WipeState.Erasing || it is WipeState.Failed }
            end()
        }
        scope.launch { inputs.distinctUntilChanged().collect(::update) }
    }

    /** The graph is gone. */
    fun end() {
        scope.cancel()
        presenter.clearAll()
    }

    private suspend fun update(now: Inputs) {
        val joined = (now.ongoing?.with as? OngoingCall.With.Group)?.chat
        val mayStay = if (now.inFront) emptySet() else now.calls.keys - setOfNotNull(joined)
        (shown - mayStay).forEach(presenter::clear)
        shown.retainAll(mayStay)
        val news = now.calls.filter { (chat, call) -> known.put(chat, call.startedMs) != call.startedMs }
        if (now.inFront || !now.messagesOn) return
        news
            .filterKeys { it in mayStay }
            .mapNotNull { (chat, call) ->
                val summary = now.chats.firstOrNull { it.id == chat && !it.muted }
                summary?.group?.let { News(chat, it.name, call) }
            }
            .forEach { show(it) }
    }

    private suspend fun show(news: News) {
        shown += news.chat
        presenter.show(news.chat, news.group, notificationName(peers.peer(news.call.host).first().name))
    }
}
