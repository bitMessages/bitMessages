package com.yet1other.bit.feature.tab.settings.page.data.storage.mapper

import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore

internal fun StorageStore.State.toModel() =
    StorageComponent.Model(
        usage =
            usage?.let { used ->
                StorageComponent.Usage(
                    total = used.total,
                    free = used.free,
                    low = used.low,
                    kinds =
                        used.kinds
                            .map { (kind, amount) ->
                                StorageComponent.Kind(
                                    kind,
                                    amount.bytes,
                                    amount.clearable,
                                    ticked = kind in ticked && amount.clearable > 0,
                                )
                            }
                            .sortedBy { it.kind },
                    other = used.other,
                    clearable = toClear.values.sum(),
                    // One whose chat is gone meanwhile has nothing to open.
                    chats =
                        used.largest.mapNotNull { amount ->
                            chats[amount.chat]?.let {
                                StorageComponent.LargeChat(
                                    amount.chat,
                                    it.title,
                                    it.group?.avatar ?: it.peer?.avatar,
                                    amount.bytes,
                                    amount.photos,
                                    amount.voice,
                                    amount.files,
                                )
                            }
                        },
                )
            },
        unreadable = unreadable,
        clearing = clearing,
    )

internal fun ClearedContent.toNotice(): StorageComponent.Notice =
    when {
        bytes > 0 -> if (all) StorageComponent.Notice.Cleared(bytes) else StorageComponent.Notice.Partly(bytes)
        all -> StorageComponent.Notice.NothingLeft
        else -> StorageComponent.Notice.NotCleared
    }

/** Photos, voice notes and files wait at their senders (ADR-049 §3). */
internal val StorageUsage.low: Boolean
    get() = free?.let { it < FileLimits.MIN_FREE_BYTES } == true

private val ChatHeader.title: ChatTitle
    get() =
        group?.let { ChatTitle.Group(it.name) }
            ?: ChatTitle.Person(
                peer?.name ?: PeerName(nickname = null, code = (kind as? ChatKind.Private)?.peerCode.orEmpty()),
            )
