package com.yet1other.bit.feature.tab.chats.page.archive.mapper

import com.yet1other.bit.feature.tab.chats.main.mapper.toRow
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.store.ArchiveStore
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** What an archived row can do. Delete chat comes later, as on Home. */
internal val ArchiveActions = setOf(ArchiveComponent.Action.Unarchive, ArchiveComponent.Action.Mute)

/** The archived chats drawn like Home rows, newest activity first. */
internal fun ArchiveStore.State.toModel(zone: TimeZone, now: Instant): ArchiveComponent.Model =
    ArchiveComponent.Model(
        rows = chats.map { it.toRow(zone, now, typing = it.id in typing, draft = drafts[it.id]) },
        actions = ArchiveActions,
        empty = loaded && chats.isEmpty(),
    )
