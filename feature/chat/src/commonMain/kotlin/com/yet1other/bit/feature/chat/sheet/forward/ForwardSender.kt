package com.yet1other.bit.feature.chat.sheet.forward

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Owns a Forward once Send is pressed (handoff task 5). It lives for the app process, not for the sheet or the chat:
 * the sheet closes at once and the chat may close too, and the rest must still go. Each target is one coroutine of
 * its own, so a chat that is gone (`NoSuchChat`) or refuses a text (`Invalid`) stops nothing else; inside a target the
 * messages go one after another, in list order.
 *
 * A private chat gets each text as a new message of yours, sent with `sendText`: no reply, reactions, original time
 * or author, so the recipient cannot see that it was forwarded. Saved messages gets the copies in one write, each
 * with its author label ([SavedItem.from]); nothing of it leaves the phone.
 */
@SingleIn(AppScope::class)
@Inject
internal class ForwardSender(
    private val chats: ChatRepository,
    private val saved: SavedMessagesRepository,
    dispatchers: AppDispatchers,
) {
    // A failure in one target is that target's only; nothing is logged, as the texts are private.
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default + CoroutineExceptionHandler { _, _ -> })

    /** [savedChat]: the id of Saved messages, so a target with it is stored instead of sent. */
    fun send(targets: List<ChatId>, savedChat: ChatId?, items: List<SavedItem>) {
        if (items.isEmpty()) return
        for (target in targets.distinct()) {
            scope.launch {
                if (target == savedChat) {
                    saved.save(items)
                } else {
                    for (item in items) chats.sendText(target, item.text, replyTo = null)
                }
            }
        }
    }
}
